# OpsPilot

> From incident detection to intelligent resolution.

OpsPilot is an incident intelligence and resolution platform for DevOps engineers, SREs and
software teams. Responders record incidents, evidence and notes; OpsPilot finds similar resolved
incidents and matching runbooks, and asks Claude for **evidence-grounded hypotheses** that cite
their sources and always stay suggestions for a human to validate.

[![Incident page with AI analysis, similar incidents and runbook recommendations](docs/images/dashboard-incident-analysis.png)](docs/demo/README.md)

**▶ [Watch the 2-minute product demo](docs/demo/opspilot-demo.mp4)** · [scenes and narration](docs/demo/README.md)

## What works today

| Area | Capabilities |
| --- | --- |
| Incident management | Services, incidents with severity, guarded lifecycle `OPEN → INVESTIGATING → RESOLVED`, mandatory resolution summaries, notes, audit timeline, filtered pagination |
| Evidence | Alerts, logs, metrics, traces, deploys and config changes attached to incidents |
| Knowledge | Runbooks with tags and service scoping; similar resolved incidents and runbook recommendations via TF-IDF retrieval |
| AI analysis | Claude (`claude-opus-5-5`) via the official Anthropic Java SDK with structured outputs, citation validation, guardrails, prompt-injection escaping, a concurrency bulkhead and a deterministic rule-based fallback; human feedback loop; offline evaluation harness |
| Dashboard | Next.js 16 app: incident list and filters, incident detail with evidence, timeline, lifecycle actions, analysis panel, related knowledge, services and runbooks |
| Operations | RFC 9457 problem details, `X-Request-Id` correlation, OpenAPI/Swagger UI, health probes, Micrometer meters, hardened containers, Compose stack |
| Quality | Backend unit/integration tests with a JaCoCo gate (90% line / 80% branch), frontend vitest, Playwright end-to-end smoke test, two k6 scenarios, CI for both apps, Dependabot |

Storage is **in memory**: data is lost on restart and the backend runs as a single instance (see
[ADR 0001](docs/adr/0001-defer-kubernetes-until-shared-persistence.md)). Authentication is not
implemented yet; do not expose OpsPilot outside a trusted network.

## Architecture

```text
Browser ──► Next.js dashboard (Server Components + Server Actions)
                │  server-side fetch, OPSPILOT_API_URL
                ▼
        Spring Boot modular monolith (Java 17)
          ├─ servicecatalog   monitored services
          ├─ incident         incidents, lifecycle, notes, evidence, timeline
          ├─ runbook          runbooks
          └─ analysis         retrieval (TF-IDF) ─► context assembly ─► generator ─► guardrails
                                                        │
                                   Claude via Anthropic SDK  or  rule-based fallback
```

The browser never calls the API directly, so the backend needs no public CORS exposure and API
details stay on the server. Details:

- [docs/architecture/ai-analysis.md](docs/architecture/ai-analysis.md) — the analysis pipeline, prompt, guardrails, fallbacks, metrics and evaluation
- [docs/architecture/frontend.md](docs/architecture/frontend.md) — dashboard structure and data flow
- [docs/api-reference.md](docs/api-reference.md) — every endpoint, conventions and a curl walkthrough
- [docs/adr](docs/adr) — architecture decision records
- [docs/review-guide.md](docs/review-guide.md) — how to review the AI intelligence and dashboard work, what was and was not verified

## Quick start

### With Docker Compose

```bash
cp .env.example .env          # optional: enable Claude, see below
docker compose up --build
node scripts/seed-demo.mjs    # optional demo data
```

Dashboard: <http://localhost:3000> · API: <http://localhost:8080> · Swagger UI:
<http://localhost:8080/swagger-ui.html>

### Without Docker

Requirements: Java 17+, Node.js 20.9+ (26 LTS recommended). No Maven installation is needed.

```bash
cd backend && ./mvnw spring-boot:run          # Windows: .\mvnw.cmd spring-boot:run
```

```bash
cd frontend && npm install && npm run dev     # http://localhost:3000
```

```bash
node scripts/seed-demo.mjs
```

### Enabling Claude

Without configuration OpsPilot uses the deterministic rule-based generator, so everything works
offline. To use Claude, set these for the backend (shell, `.env` or your secret manager; never
commit them):

```bash
OPSPILOT_AI_PROVIDER=anthropic
ANTHROPIC_API_KEY=...            # from the Claude Console
```

Optional: `OPSPILOT_AI_MODEL` (default `claude-opus-5-5`), `OPSPILOT_AI_EFFORT` (default `high`),
`OPSPILOT_AI_TIMEOUT` (default `90s`). `GET /api/v1/analysis/status` and the dashboard show which
provider is active. Server-side refusal fallbacks are on by default
(`opspilot.ai.anthropic.server-side-fallbacks`). Each analysis is a paid model call; token usage is
recorded on every analysis and in the `opspilot.analysis.tokens` meter.

## Verify

| What | Command |
| --- | --- |
| Backend tests and coverage gate | `cd backend && ./mvnw verify` (report: `target/site/jacoco/index.html`) |
| Frontend checks | `cd frontend && npm run lint && npm run typecheck && npm test && npm run build` |
| End-to-end smoke (stack running) | `cd frontend && npm run e2e -- http://localhost:3000` (needs Playwright + Chromium) |
| AI regression evaluation | part of `./mvnw verify` (`RuleBasedEvaluationTests`); live Claude: `OPSPILOT_LLM_EVAL=true ./mvnw test -Dtest=ClaudeLiveEvaluationTests` (paid) |
| Load | `k6 run load-tests/k6/incident-lifecycle.js` and `load-tests/k6/incident-analysis.js` |

See [docs/development.md](docs/development.md) for the full development and QA guide.

## Repository layout

```text
backend/       Spring Boot API (Java 17, Maven Wrapper)
frontend/      Next.js dashboard
docs/          architecture, API reference, ADRs, development guide
load-tests/    k6 scenarios
scripts/       demo data seeding
compose.yaml   backend + dashboard stack
```

## Roadmap

1. Oracle persistence with versioned migrations (unblocks multiple replicas).
2. Authentication, teams and role-based access.
3. Telemetry ingestion (alerts and deploy webhooks) to attach evidence automatically.
4. Semantic retrieval with embeddings once evaluation shows TF-IDF is the bottleneck.
5. Streaming analysis responses and asynchronous analysis jobs.
6. OCI deployment with observability dashboards.

AI output is presented as hypotheses with supporting evidence and human review, never as an
autonomous operational decision. OpsPilot does not execute remediation.

## Contributing

Read [AGENTS.md](AGENTS.md) for architecture constraints, conventions and the definition of done.
Keep changes focused, include tests for behavior changes and use Conventional Commits. The pull
request template lists the checks to run.

## Versioning

Semantic Versioning, currently `0.1.0-SNAPSHOT`. Changes are recorded in
[CHANGELOG.md](CHANGELOG.md); tags use `vMAJOR.MINOR.PATCH`.
