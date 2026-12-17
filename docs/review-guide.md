# Review guide: AI incident intelligence and dashboard

This guide walks a reviewer through the `feat/ai-incident-intelligence` branch: what it adds,
the order to read it in, how it was verified and what remains open.

## Summary

The branch takes OpsPilot from an incident-management API to a working incident-intelligence
product:

- **Evidence and knowledge**: evidence and notes on incidents, runbooks, similar resolved
  incidents and runbook recommendations (TF-IDF retrieval).
- **AI analysis**: Claude (`claude-opus-5-5`) via the official Anthropic Java SDK produces
  root-cause hypotheses and next steps that must cite the evidence, notes, incidents and runbooks
  they rely on. Guardrails, prompt-injection escaping, a bulkhead, metrics, a human feedback loop
  and a deterministic rule-based fallback keep it safe and keep OpsPilot working without a model.
- **Evaluation**: 11 labelled scenarios gate CI; a live Claude evaluation is opt-in.
- **Dashboard**: a Next.js 16 app covering the whole responder flow, with a
  [2-minute captioned demo video](demo/README.md).
- **Quality and operations**: coverage gate, frontend CI with a browser end-to-end test, k6
  analysis scenario, containerized dashboard in Compose, Dependabot, templates, documentation.

Size: 67 commits, about 175 files (a large share is `frontend/package-lock.json`).

## Suggested review order

1. **Decisions first**: [ADR 0002](adr/0002-evidence-grounded-ai-analysis.md) (AI analysis) and
   [ADR 0003](adr/0003-server-side-dashboard-data-access.md) (dashboard data access).
2. **AI pipeline**: [architecture/ai-analysis.md](architecture/ai-analysis.md), then the code in
   this order:
   - `backend/src/main/java/com/opspilot/analysis/AnalysisContextAssembler.java` — what the model sees
   - `analysis/llm/AnalysisPrompt.java` and `resources/prompts/incident-analysis-v1.txt` — prompt and escaping
   - `analysis/llm/ClaudeHypothesisGenerator.java` — the SDK call, structured output, error mapping
   - `analysis/AnalysisGuardrails.java` — citation validation and caps
   - `analysis/IncidentAnalysisService.java` — orchestration, fallback, metrics, timeline
   - `analysis/RuleBasedHypothesisGenerator.java` — the deterministic fallback
3. **Evaluation**: `backend/src/test/java/com/opspilot/analysis/evaluation/` and
   `backend/src/test/resources/evaluation/incident-scenarios.json`.
4. **Domain additions**: `incident/` (evidence, notes), `runbook/`, `analysis/retrieval/`.
5. **Dashboard**: [architecture/frontend.md](architecture/frontend.md), then
   `frontend/src/lib/api.ts`, `frontend/src/app/actions.ts`,
   `frontend/src/app/incidents/[incidentId]/page.tsx`, `frontend/src/components/analysis-panel.tsx`.
6. **Delivery**: `.github/workflows/`, `compose.yaml`, `frontend/Dockerfile`, `backend/pom.xml`
   (JaCoCo, Anthropic SDK, springdoc).
7. **Docs**: [README](../README.md), [api-reference.md](api-reference.md),
   [development.md](development.md), [CHANGELOG](../CHANGELOG.md), [AGENTS.md](../AGENTS.md).

## What was verified

| Check | Result |
| --- | --- |
| `./mvnw verify` (every backend commit) | 135 tests pass, 1 skipped (live Claude evaluation); coverage 97.8% line, 85.4% branch |
| Rule-based evaluation | 11/11 scenarios: top-1 1.00, top-3 1.00, citation validity 1.00, injection resistance 1.00 |
| Claude integration | Request construction, structured output parsing, refusals, truncation, rate limits, auth and server errors tested against a local stub of the Messages API; Spring wiring tested end to end against the stub |
| Frontend | ESLint, TypeScript, 31 vitest tests (including Server Actions; a deliberate mutation of the actions made 3 fail) and production build pass |
| End-to-end | Playwright smoke test (register service → resolve incident, plus a check that every static asset loads) and 9 edge-case checks (not-found, validation, 409 on a stale page, invalid filters, backend outage) pass locally and in GitHub Actions, against the standalone server the image ships |
| Load | k6 analysis scenario: 769 iterations, 0% failures, 100% checks, analysis p95 ≈ 3 ms, retrieval p95 ≈ 4 ms (rule-based, local) |
| API reference | Behavioral claims checked against a running backend |
| Containers | Both images build in GitHub Actions; `docker compose config` valid; backend healthcheck command tested against a running backend |
| CI | Backend CI and Frontend CI (verify + e2e) green on GitHub for the branch head |
| Demo | `docs/demo/opspilot-demo.mp4` recorded from the running product; frames reviewed |

## Not verified

- **Live Claude calls**: no API key was available, so no request reached the real Anthropic API.
  Run the live evaluation once before relying on Claude output:
  `OPSPILOT_LLM_EVAL=true ANTHROPIC_API_KEY=... ./mvnw test -Dtest=ClaudeLiveEvaluationTests` (paid,
  about eleven requests).
- **The Compose stack as a whole**: both images build in CI, but `docker compose up` (the
  dashboard waiting on the backend healthcheck inside Docker) was not run end to end.

## Things to decide

1. **Merge strategy**: a merge commit keeps the individual commits on `main`; squash would collapse
   them into one.
2. **Server-side refusal fallbacks** are on by default
   (`opspilot.ai.anthropic.server-side-fallbacks=true`): if Claude declines a request, the API
   retries it on a fallback model. Turn it off if every analysis must come from the configured
   model.
3. **Cost controls**: analyses are on demand only. Consider a per-incident or daily budget before
   enabling Claude for many users.
4. **Next milestone**: persistence (see `AGENTS.md`), which also unblocks authentication.
