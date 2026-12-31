# Review guide

How to look through OpsPilot in a sensible order, how it was verified, and what was not.

## See it first

- [Watch the demo](demo/README.md) (2 min 26 s), or
- run it: `node scripts/start-local.mjs` (no Docker), or `docker compose up --build` (with Oracle). The
  [README](../README.md#quick-start) has the details and the sign-in names.

## Suggested reading order

1. **Decisions**: the [architecture decision records](adr). Each states the alternatives and the known
   limitations. 0002 (AI analysis), 0004 (Oracle), 0005 (sessions and roles) and 0006 (alert webhook)
   carry the most weight.
2. **Incidents and persistence**: `incident/Incident.java` (lifecycle rules),
   `incident/IncidentApplicationService.java` (one transaction per use case),
   `incident/JdbcIncidentRepository.java` (optimistic locking), `db/migration/V1…V4`.
3. **Alert ingestion**: `alerting/AlertIngestionService.java`, then the simultaneous-delivery tests in
   `AlertWebhookIntegrationTests`.
4. **Access control**: `access/SecurityConfiguration.java` (every rule on one screen),
   `access/SessionService.java`, then `RoleAuthorizationIntegrationTests`.
5. **AI pipeline**: [architecture/ai-analysis.md](architecture/ai-analysis.md), then
   `AnalysisContextAssembler` (what the model sees), `llm/AnalysisPrompt` (escaping),
   `llm/ClaudeHypothesisGenerator` (SDK call and error mapping), `AnalysisGuardrails` (citation checks) and
   `IncidentAnalysisService` (fallback).
6. **Dashboard**: [architecture/frontend.md](architecture/frontend.md), then `src/lib/api.ts`,
   `src/lib/session.ts`, `src/app/actions.ts` and `src/app/(dashboard)/incidents/[incidentId]/page.tsx`.
7. **Delivery**: `compose.yaml` and `.github/workflows/`.

Java paths are relative to `backend/src/main/java/com/opspilot/`, dashboard paths to `frontend/`.

## What was verified

Results of 2026-12-31. All of it runs in GitHub Actions on every relevant change, so the current state is
in the Actions tab.

| Check | Result |
| --- | --- |
| Backend, H2 in Oracle mode | 254 tests, 0 failures, 1 skipped (the paid Claude evaluation); 98.4% line and 89.4% branch coverage |
| Backend, the same suite on Oracle 23.26 | 254 tests, 0 failures, 1 skipped |
| Concurrency | Eight simultaneous deliveries of one alert create one incident; concurrent status changes never overwrite each other. On H2 and Oracle |
| Rule-based analysis | 11 of 11 labelled scenarios, including prompt injection attempts |
| Claude integration | Requests, structured output, refusals, truncation, rate limits, authentication and server errors, against a local stub of the Messages API |
| Dashboard | ESLint, TypeScript, 60 unit tests, production build |
| Compose stack with Oracle | Starts from nothing with `docker compose up`; responder flow, edge cases with API outage, roles, and alert webhook pass in Chromium |
| Data survival | The same 1,662 incidents and 9 services before and after replacing every container |
| Load, on that stack | 0 failed of about 7,200 requests with up to 5 users; p95 8 ms per lifecycle request and 39 ms per rule-based analysis |
| Local start without Docker | `start-local.mjs` on Windows 10: first start, restart with kept data, occupied port 8080, Ctrl+C |

## Not verified

- **Live Claude calls.** No API key was available, so no request ever reached the Anthropic API. Run the
  evaluation once before relying on Claude's output (paid, about eleven requests):
  `OPSPILOT_LLM_EVAL=true ANTHROPIC_API_KEY=... ./mvnw test -Dtest=ClaudeLiveEvaluationTests`.
- **A real Alertmanager or Grafana.** The tests send the documented payload format, not notifications from
  a running instance.
- **`start-local.mjs` on macOS and Linux.** It was only run on Windows.
- **High load.** The load tests catch regressions; they do not establish capacity.

## Open decisions

1. **Cost controls**: analyses run on demand only. Consider a daily budget before enabling Claude for many
   users.
2. **Server-side refusal fallbacks** are on (`opspilot.ai.anthropic.server-side-fallbacks=true`): if Claude
   declines a request, the API retries it on another model. Turn this off if every analysis must come from
   the configured model.
3. **Company sign-in (OIDC)** should replace local passwords before use by a larger organisation (ADR 0005).
