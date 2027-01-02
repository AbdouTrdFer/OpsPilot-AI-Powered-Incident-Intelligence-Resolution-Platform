# Development and QA guide

How to work on OpsPilot and how a change is validated before it is merged.

## Toolchain

| Tool | Version | Notes |
| --- | --- | --- |
| Java | 17+ | CI uses Temurin 17; the Maven Wrapper downloads Maven |
| Node.js | 20.9+ (26 LTS in CI and the image) | dashboard and scripts |
| Docker + Compose | any recent | optional, for the full stack and the Oracle tests |
| k6 | 1.x | optional, load tests |
| Playwright | any recent, with Chromium | optional, end-to-end smoke test (`npm install --no-save playwright && npx playwright install chromium`) |

## Everyday loop

To just run the product, use `node scripts/start-local.mjs`. To work on it with hot reload:

```bash
# terminal 1: API on :8080 (rule-based analysis unless OPSPILOT_AI_PROVIDER=anthropic)
# "local" uses an H2 file in backend/data/ instead of Oracle; delete that folder for a clean start.
node scripts/setup-env.mjs && set -a && . ./.env && set +a     # admin password for the first sign-in
cd backend && SPRING_PROFILES_ACTIVE=local ./mvnw spring-boot:run

# terminal 2: dashboard on :3000 with hot reload
cd frontend && npm run dev

# once per database
node scripts/seed-demo.mjs
```

To develop against Oracle instead, run `node scripts/setup-env.mjs` and `docker compose up -d --wait oracle`,
export `OPSPILOT_DB_PASSWORD` from `.env` and start the backend without the profile. Compose reads `.env` by
itself; a backend started from a terminal or IDE does not.

## Test strategy

| Layer | What it proves | Where | Runs in CI |
| --- | --- | --- | --- |
| Backend unit tests | Domain rules (lifecycle, runbooks, evidence), retrieval math, guardrails, prompt escaping, parsing of model output | `backend/src/test/java/**/*Tests.java` | yes |
| Backend integration tests | The real HTTP API on a random port: status codes, problem details, validation, CORS, OpenAPI, wiring of the Claude provider against a local stub server | `*IntegrationTests.java` | yes |
| Persistence contract | Exact round trips (Unicode, nanoseconds, long text), ordering and paging, optimistic locking under real concurrency, rollback of partial changes, constraints, state shared by two application instances | `persistence/PersistenceContractTests`, run on H2 by `DefaultDatabasePersistenceTests` and on real Oracle by `OraclePersistenceTests` (Testcontainers) | yes, both |
| Full suite on Oracle | Every backend test above with Oracle instead of H2 | CI job "Full test suite on Oracle" (`OPSPILOT_TEST_DB_URL`) | yes |
| Alert ingestion | Mapping, idempotency, eight simultaneous deliveries, token separation | `alerting/*Tests`, `e2e/alerts.mjs` | yes |
| AI evaluation (offline) | Top-1/top-3 hypothesis accuracy, citation validity and prompt-injection resistance on 11 labelled scenarios; fails below thresholds | `analysis/evaluation/RuleBasedEvaluationTests` | yes |
| AI evaluation (live) | The same scenarios against Claude | `ClaudeLiveEvaluationTests`, needs `OPSPILOT_LLM_EVAL=true` and credentials | no (paid) |
| Coverage gate | ≥ 90% line and ≥ 80% branch coverage | JaCoCo in `./mvnw verify` | yes |
| Frontend unit tests | API client, form parsers, formatting, Server Actions (validation short-circuit, refresh, redirect, error mapping) | `frontend/src/**/*.test.ts` (vitest) | yes |
| Frontend static checks | ESLint, TypeScript with generated route types, production build | `npm run lint`, `npm run typecheck`, `npm run build` | yes |
| End-to-end | The full responder flow in Chromium against a real backend, failing on any broken stylesheet or script | `frontend/e2e/smoke.mjs` | yes |
| End-to-end edge cases | Unknown/malformed ids, 404 route, server-side validation, stale-page conflict (409), invalid filters, backend outage | `frontend/e2e/edge-cases.mjs` | yes |
| Containers | Both Docker images build | `docker build` steps in both workflows | yes |
| Full stack | `docker compose up` with Oracle passes every browser suite and both load tests, and keeps its data when all containers are replaced; the demo is recorded from it | `.github/workflows/full-stack.yml` | yes |
| Load | Lifecycle and analysis throughput/latency regressions | `load-tests/k6/*.js` | yes, on the full stack |

No test calls the real Anthropic API unless explicitly enabled. Claude integration tests use
`StubAnthropicServer`, a JDK HTTP server that returns canned Messages API responses, so they check
request construction, structured-output parsing, refusals, truncation, rate limits, authentication
and server errors deterministically.

## Validating a change

Backend:

```bash
cd backend
./mvnw verify                      # tests, evaluation, coverage gate
open target/site/jacoco/index.html # coverage report
```

Frontend:

```bash
cd frontend
npm run lint && npm run typecheck && npm test && npm run build
```

End-to-end (backend on :8080, then):

```bash
cd frontend
npm run build && OPSPILOT_API_URL=http://localhost:8080 npm start &
npm run e2e -- http://localhost:3000 ./e2e-artifacts   # screenshots land in e2e-artifacts/

# edge cases; the third URL is an optional dashboard whose OPSPILOT_API_URL points nowhere
npm run e2e:edge -- http://localhost:3000 http://localhost:8080 http://localhost:3001
```

Load (backend running):

```bash
export OPSPILOT_ADMIN_PASSWORD="$(sed -n 's/^OPSPILOT_ADMIN_PASSWORD=//p' .env)"
k6 run load-tests/k6/incident-lifecycle.js
k6 run load-tests/k6/incident-analysis.js
```

Without Docker, `OraclePersistenceTests` is reported as *skipped*, never as passed. H2 in Oracle mode is
fast feedback, not proof of Oracle compatibility. To run everything on Oracle locally:

```bash
OPSPILOT_TEST_DB_URL="jdbc:tc:oracle:23.26.4-slim-faststart:///FREEPDB1" ./mvnw test
```

## Changing the database schema

1. Add the next `backend/src/main/resources/db/migration/V<n>__<description>.sql`. Never edit a migration
   that has been merged: Flyway validates checksums and refuses to start.
2. Write SQL that both Oracle and H2's Oracle mode accept, and put `CLOB` columns last in `INSERT`s.
3. Text that can exceed 1000 characters is a `CLOB`; `VARCHAR2` is limited to 4000 bytes.
4. Extend `PersistenceContractTests` and check the Oracle CI job, not only the local run.

## Changing the AI analysis

1. Change the prompt in `backend/src/main/resources/prompts/` **and** bump
   `AnalysisPrompt.VERSION`; analyses record the prompt version, so results stay attributable.
2. Keep every claim citable: the guardrails cap uncited confidence and the evaluation checks that
   citations reference real sources.
3. Add or adjust scenarios in `backend/src/test/resources/evaluation/incident-scenarios.json`
   (expected hypothesis keywords, aliases and forbidden claims). Include adversarial evidence when
   touching prompt construction.
4. Run `./mvnw verify` for the offline gate. For prompt or model changes, also run the live
   evaluation once with a budget in mind:

   ```bash
   OPSPILOT_LLM_EVAL=true ANTHROPIC_API_KEY=... ./mvnw test -Dtest=ClaudeLiveEvaluationTests
   ```

5. Record significant decisions in an ADR (see `docs/adr/0002-evidence-grounded-ai-analysis.md`).

## Conventions

- Conventional Commits (`feat(frontend): …`, `fix(analysis): …`, `docs: …`).
- One behavior change per commit, with its tests.
- No secrets in the repository: `.env` is ignored and `.env.example` holds names only.
- Problem details for every API error; never return stack traces or exception messages.
- Frontend form limits must mirror the backend's bean-validation limits (`src/lib/forms.ts`).

## Troubleshooting

| Symptom | Cause and fix |
| --- | --- |
| Dashboard shows "The OpsPilot API could not be reached" | Backend not running or `OPSPILOT_API_URL` wrong. Check `curl localhost:8080/actuator/health`. |
| Backend fails to start: `Could not resolve placeholder 'OPSPILOT_DB_PASSWORD'` | No database configured. Use the `local` profile or set the Oracle variables from `.env`. |
| Sign-in fails with the password from `.env` | The administrator is created once, with the password set at that time. Change it on the Users page, or start with an empty database. |
| Sign-in seems to work but returns to the sign-in page | The browser dropped the `Secure` cookie because the dashboard was opened over plain HTTP on an address other than `localhost`. Use HTTPS, or set `OPSPILOT_COOKIE_SECURE=false` on a test network. |
| `Database may be already in use` in `backend/data/api.log` | Another OpsPilot process uses the local H2 file. Stop it, then start again. |
| Backend fails with `ORA-01017` after changing `.env` | The password only applies when the volume is first created. Restore the old value, or delete the data with `docker compose down --volumes`. |
| `Found more than one migration with version …` | Leftover build output from another branch. Run `./mvnw clean`. |
| `409 Concurrent update` | Someone else changed the same incident or runbook first. Reload and decide again; nothing was overwritten. |
| Analyses show `FALLBACK` with a reason | Claude was unavailable, timed out, refused or returned output that failed validation. The reason names which; see `docs/architecture/ai-analysis.md`. |
| `analysis/status` says rule-based although a key is set | `OPSPILOT_AI_PROVIDER` must be `anthropic`; the key alone does not enable the provider. |
| Strange `ClassNotFoundException` from a running jar | The jar was rebuilt underneath the running JVM by `./mvnw package/verify`. Restart it, or run a copy of the jar. |
| Dashboard renders without any styling | An older dashboard process (shown as `next-server` in `ps`) is still bound to the port and references assets from a previous build. Stop it and start the current build. The smoke test fails on this. |
