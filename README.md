# OpsPilot

> From incident detection to intelligent resolution.

OpsPilot is an incident intelligence and resolution platform for DevOps engineers, SREs and
software teams. Monitoring alerts open incidents, and responders add evidence and notes; OpsPilot finds similar resolved
incidents and matching runbooks, and asks Claude for **evidence-grounded hypotheses** that cite
their sources and always stay suggestions for a human to validate.

[![Incident page with AI analysis, similar incidents and runbook recommendations](docs/images/dashboard-incident-analysis.png)](docs/demo/README.md)

**▶ [Watch the product demo (2 min 26 s)](docs/demo/opspilot-demo.mp4)** · [scenes and narration](docs/demo/README.md)

## What works today

| Area | Capabilities |
| --- | --- |
| Incident management | Services, incidents with severity, guarded lifecycle `OPEN → INVESTIGATING → RESOLVED`, mandatory resolution summaries, notes, audit timeline, filtered pagination |
| Evidence | Alerts, logs, metrics, traces, deploys and config changes attached to incidents |
| Knowledge | Runbooks with tags and service scoping; similar resolved incidents and runbook recommendations via TF-IDF retrieval |
| AI analysis | Claude (`claude-opus-5-5`) via the official Anthropic Java SDK with structured outputs, citation validation, guardrails, prompt-injection escaping, a concurrency bulkhead and a deterministic rule-based fallback; human feedback loop; offline evaluation harness |
| Dashboard | Next.js 16 app: incident list and filters, incident detail with evidence, timeline, lifecycle actions, analysis panel, related knowledge, services and runbooks |
| Persistence | Oracle AI Database with Flyway migrations, one transaction per use case, optimistic locking (`409` instead of lost updates), readiness tied to the database |
| Alert ingestion | Authenticated webhook for Alertmanager and Grafana that opens incidents and attaches alerts as evidence, safe against repeated and simultaneous deliveries |
| Access control | Sign-in with immediate revocation, `ADMIN` / `RESPONDER` / `VIEWER` roles enforced by the API, user administration, and the responsible user on every timeline entry |
| Operations | RFC 9457 problem details, `X-Request-Id` correlation, OpenAPI/Swagger UI, health probes, Micrometer meters, hardened containers, Compose stack |
| Quality | Backend unit/integration tests with a JaCoCo gate (90% line / 80% branch), frontend vitest, four Playwright end-to-end suites, two k6 scenarios; CI runs all of it, including the complete Compose stack on Oracle; Dependabot |

Data lives in Oracle, survives restarts and can be shared by several backend replicas (see
[ADR 0004](docs/adr/0004-oracle-persistence.md)). Everyone signs in, and roles decide what they can
change (see [ADR 0005](docs/adr/0005-sessions-and-roles.md)). Put a TLS reverse proxy with rate limiting
in front before exposing OpsPilot beyond a trusted network.

## Architecture

```text
Browser ──► Next.js dashboard (Server Components + Server Actions)
                │  server-side fetch, OPSPILOT_API_URL
                ▼
        Spring Boot modular monolith (Java 17)
          ├─ access           sign-in, sessions, roles, users
          ├─ alerting         Alertmanager/Grafana webhook ◄── monitoring
          ├─ servicecatalog   monitored services
          ├─ incident         incidents, lifecycle, notes, evidence, timeline
          ├─ runbook          runbooks
          └─ analysis         retrieval (TF-IDF) ─► context assembly ─► generator ─► guardrails
                                                        │
                                   Claude via Anthropic SDK  or  rule-based fallback
                │  Spring JDBC, Flyway migrations
                ▼
        Oracle AI Database
```

The browser never calls the API directly, so the backend needs no public CORS exposure and API
details stay on the server. Details:

- [docs/architecture/ai-analysis.md](docs/architecture/ai-analysis.md) — the analysis pipeline, prompt, guardrails, fallbacks, metrics and evaluation
- [docs/architecture/frontend.md](docs/architecture/frontend.md) — dashboard structure and data flow
- [docs/api-reference.md](docs/api-reference.md) — every endpoint, conventions and a curl walkthrough
- [docs/alerting.md](docs/alerting.md) — connect Alertmanager or Grafana
- [docs/adr](docs/adr) — architecture decision records
- [docs/review-guide.md](docs/review-guide.md) — suggested reading order, what was and was not verified

## Quick start

### With Docker Compose

```bash
node scripts/setup-env.mjs    # creates .env with random local passwords, including the admin's
docker compose up --build     # Oracle, API and dashboard; the first start takes a few minutes
node scripts/seed-demo.mjs    # optional demo data
```

Oracle needs about 2 GB of memory and a 1.3 GB image download. `docker compose down` keeps the data;
`docker compose down --volumes` deletes it.

Dashboard: <http://localhost:3000> · API: <http://localhost:8080> · Swagger UI:
<http://localhost:8080/swagger-ui.html>

### Without Docker

Requirements: Java 17+ and Node.js 20.9+ (26 LTS recommended). Works on Windows, macOS and Linux.

```bash
node scripts/start-local.mjs
```

This creates `.env`, builds and starts the API and the dashboard, adds demo data on the first start, and
prints the addresses. The first start takes a few minutes, later ones about 20 seconds. Ctrl+C stops
everything and keeps the data; `--reset` starts over with an empty database.

An H2 file database in Oracle mode (`backend/data/`) stands in for Oracle, with the same repositories and
migrations. It is for demos and development only.

### Signing in

| User | Role | Password in `.env` |
| --- | --- | --- |
| `admin` | `ADMIN` | `OPSPILOT_ADMIN_PASSWORD` |
| `responder` (demo data) | `RESPONDER` | `OPSPILOT_DEMO_PASSWORD` |
| `viewer` (demo data) | `VIEWER` | `OPSPILOT_DEMO_PASSWORD` |

Then let an alert open an incident: `node scripts/send-alert.mjs`.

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
| Backend tests and coverage gate | `cd backend && ./mvnw verify` (report: `target/site/jacoco/index.html`); with Docker running this includes the persistence tests on real Oracle |
| Frontend checks | `cd frontend && npm run lint && npm run typecheck && npm test && npm run build` |
| End-to-end (stack running) | `cd frontend`, then `npm run e2e`, `e2e:edge`, `e2e:roles` and `e2e:alerts` (needs Playwright + Chromium) |
| AI regression evaluation | part of `./mvnw verify` (`RuleBasedEvaluationTests`); live Claude: `OPSPILOT_LLM_EVAL=true ./mvnw test -Dtest=ClaudeLiveEvaluationTests` (paid) |
| Load | `k6 run load-tests/k6/incident-lifecycle.js` and `load-tests/k6/incident-analysis.js` |
| Everything on the Compose stack | the "Full stack" workflow in GitHub Actions |

See [docs/development.md](docs/development.md) for the full development and QA guide.

## Repository layout

```text
backend/       Spring Boot API (Java 17, Maven Wrapper)
frontend/      Next.js dashboard
docs/          architecture, API reference, ADRs, development guide
load-tests/    k6 scenarios
scripts/       local setup and start, demo data, sample alerts
compose.yaml   Oracle + backend + dashboard stack
```

## Roadmap

1. Semantic retrieval with Oracle AI Vector Search once evaluation shows TF-IDF is the bottleneck.
2. Streaming analysis responses and asynchronous analysis jobs.
3. OCI deployment with observability dashboards.
4. Company sign-in (OIDC) and teams.
5. Deployment and log collectors that attach evidence automatically, next to alerts.

AI output is presented as hypotheses with supporting evidence and human review, never as an
autonomous operational decision. OpsPilot does not execute remediation.

## Contributing

Read [AGENTS.md](AGENTS.md) for architecture constraints, conventions and the definition of done.
Keep changes focused, include tests for behavior changes and use Conventional Commits. The pull
request template lists the checks to run.

## Versioning

Semantic Versioning, currently `0.1.0-SNAPSHOT`. Changes are recorded in
[CHANGELOG.md](CHANGELOG.md); tags use `vMAJOR.MINOR.PATCH`.
