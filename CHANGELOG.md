# Changelog

All notable changes to OpsPilot will be documented in this file.

The project uses Semantic Versioning. While the major version is zero, minor releases may still contain breaking API changes; those changes must be called out explicitly here.

## [Unreleased]

### Added

#### Persistence

- Oracle AI Database storage for services, incidents, timelines, evidence, runbooks and analyses, using Spring JDBC behind the existing repository interfaces and Flyway migrations (ADR 0004);
- optimistic locking for incidents and runbooks: competing updates get `409 Concurrent update` instead of overwriting each other;
- status changes, notes, evidence and analyses commit together with their timeline entry;
- `503 Storage unavailable` problem details and a readiness probe that follow the database;
- an Oracle service in Compose, `scripts/setup-env.mjs` for random local passwords and a `local` profile (H2 file) for machines without Docker;
- a persistence contract that runs on H2 and on real Oracle (Testcontainers), and a CI job that runs the whole backend suite on Oracle.

#### Running it

- `node scripts/start-local.mjs` builds and starts everything without Docker, on Windows, macOS and Linux;
- the "Full stack" workflow runs the Compose stack on Oracle with every browser suite, both load tests and a data survival check;
- a new demo video, recorded from that stack: alert, investigation, analysis, resolution and roles.

#### Alert ingestion

- `POST /api/v1/webhooks/alertmanager` opens incidents from Alertmanager and Grafana alerts and attaches them as evidence (ADR 0006, `docs/alerting.md`);
- repeated and simultaneous deliveries are recognised, so each alert is recorded once;
- a separate `OPSPILOT_WEBHOOK_TOKEN` that works only for the webhook;
- `scripts/send-alert.mjs` to try it without a monitoring system, and the `opspilot.alerts.received` meter.

#### Access control

- sign-in with random, revocable session tokens stored as hashes, and BCrypt passwords (ADR 0005);
- `ADMIN`, `RESPONDER` and `VIEWER` roles enforced by the API, with `401` and `403` problem details;
- user administration in the API and on a new Users page; disabling a user or changing a password ends their sessions;
- a sign-in page, role-aware controls and sign-out in the dashboard, with the token in an `HttpOnly` cookie;
- the timeline records and shows who acted;
- browser tests for roles, and seeded `responder` and `viewer` demo accounts (`OPSPILOT_DEMO_PASSWORD`).

#### AI incident intelligence

- evidence capture on incidents (`ALERT`, `LOG`, `METRIC`, `TRACE`, `DEPLOYMENT`, `CONFIG_CHANGE`, `OTHER`) and investigation notes on the timeline;
- runbooks with tags and service scoping (`/api/v1/runbooks`);
- similar resolved incidents and runbook recommendations using TF-IDF cosine retrieval;
- evidence-grounded incident analysis: context assembly with citation labels, Claude (`claude-opus-5-5`) through the official Anthropic Java SDK with structured outputs, adaptive thinking, configurable effort and server-side refusal fallbacks;
- deterministic rule-based generator used when no provider is configured and as automatic fallback on timeouts, refusals, rate limits or invalid model output;
- guardrails: citation validation, uncited-claim confidence cap, hypothesis/step limits, human-approval marking of risky actions, mandatory disclaimer;
- prompt-injection defences: untrusted incident text is escaped and delimited, the versioned system prompt treats it as data;
- concurrency bulkhead for model calls, Micrometer meters for runs, latency, tokens and feedback;
- responder feedback on analyses (`ACCEPTED`, `PARTIALLY_HELPFUL`, `REJECTED`) recorded on the timeline;
- offline evaluation harness with 11 labelled scenarios gating CI, plus an opt-in live Claude evaluation;
- ADR 0002 and `docs/architecture/ai-analysis.md`.

#### Dashboard

- Next.js 16 dashboard: incident list with filters and pagination, declare-incident form, incident detail with evidence, timeline, notes, lifecycle actions, AI analysis panel with citations and review, similar incidents and runbook recommendations, services and runbooks pages;
- server-only API access through Server Components and Server Actions;
- container image (standalone output) and a `dashboard` service in Compose that waits for a backend healthcheck.

#### Platform and quality

- `GET /api/v1/services` listing, OpenAPI document and Swagger UI (toggle with `OPSPILOT_API_DOCS_ENABLED`), configurable CORS for `/api/**`;
- consistent problem details for malformed parameters and invalid arguments;
- JaCoCo coverage gate (90% line, 80% branch) and CI report artifacts;
- frontend CI (lint, typecheck, vitest, build) and a Playwright end-to-end smoke test against a real backend;
- k6 scenario for retrieval and analysis that refuses to run against a paid provider without `ALLOW_LLM=true`;
- demo seed script, Dependabot, pull request and issue templates;
- Server Action unit tests, end-to-end edge-case checks (not-found, validation, stale-page conflicts, backend outage), a static-asset check in the smoke test, e2e against the standalone server and a dashboard image build in CI, and retries for the Maven download;
- a captioned two-minute product demo video (`docs/demo/`);
- API reference, dashboard architecture and development/QA guides.

#### Incident management foundation

- bounded incident pagination and filtering;
- incident lifecycle transitions with required resolution summaries;
- chronological incident audit events;
- liveness and readiness probes with graceful shutdown;
- request correlation identifiers;
- non-root container packaging and local Compose configuration;
- automated backend and container verification; and
- a repeatable k6 incident-lifecycle scenario.

### Changed

- every API call except sign-in, health and the API description needs a session token; set `OPSPILOT_ADMIN_PASSWORD` to create the first administrator;
- the backend needs a database: set `OPSPILOT_DB_PASSWORD` for Oracle or use the `local` profile;
- incident filtering and paging run in SQL, and blank optional descriptions are stored and returned as `null`;
- the incident collection response now uses a page envelope instead of a bare JSON array;
- project documentation now distinguishes implemented features from the planned architecture;
- the incident timeline records notes, evidence, analyses and reviews in addition to lifecycle changes;
- the README describes the implemented product and links to detailed documentation.

### Fixed

- prompts, audit text and metric tags no longer depend on the server locale (a French JVM rendered similarity scores as `0,73`).

## Release process

1. Move unreleased entries under a dated version heading.
2. Remove `-SNAPSHOT` from the Maven project version.
3. Run `./mvnw verify`, the frontend checks and the end-to-end smoke test, and build both containers.
4. Merge the release commit and create an annotated `vMAJOR.MINOR.PATCH` tag.
5. Publish release notes from this changelog.
6. Advance the Maven version to the next development snapshot.
