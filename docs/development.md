# Development and QA guide

How to work on OpsPilot and how a change is validated before it is merged.

## Toolchain

| Tool | Version | Notes |
| --- | --- | --- |
| Java | 17+ | CI uses Temurin 17; the Maven Wrapper downloads Maven |
| Node.js | 20.9+ (26 LTS in CI and the image) | dashboard and scripts |
| Docker + Compose | any recent | optional, for the full stack |
| k6 | 1.x | optional, load tests |
| Playwright | any recent, with Chromium | optional, end-to-end smoke test (`npm install --no-save playwright && npx playwright install chromium`) |

## Everyday loop

```bash
# terminal 1: API on :8080 (rule-based analysis unless OPSPILOT_AI_PROVIDER=anthropic)
cd backend && ./mvnw spring-boot:run

# terminal 2: dashboard on :3000 with hot reload
cd frontend && npm run dev

# once per backend start (storage is in memory)
node scripts/seed-demo.mjs
```

## Test strategy

| Layer | What it proves | Where | Runs in CI |
| --- | --- | --- | --- |
| Backend unit tests | Domain rules (lifecycle, runbooks, evidence), retrieval math, guardrails, prompt escaping, parsing of model output | `backend/src/test/java/**/*Tests.java` | yes |
| Backend integration tests | The real HTTP API on a random port: status codes, problem details, validation, CORS, OpenAPI, wiring of the Claude provider against a local stub server | `*IntegrationTests.java` | yes |
| AI evaluation (offline) | Top-1/top-3 hypothesis accuracy, citation validity and prompt-injection resistance on 11 labelled scenarios; fails below thresholds | `analysis/evaluation/RuleBasedEvaluationTests` | yes |
| AI evaluation (live) | The same scenarios against Claude | `ClaudeLiveEvaluationTests`, needs `OPSPILOT_LLM_EVAL=true` and credentials | no (paid) |
| Coverage gate | ≥ 90% line and ≥ 80% branch coverage | JaCoCo in `./mvnw verify` | yes |
| Frontend unit tests | API client, form parsers, formatting, Server Actions (validation short-circuit, refresh, redirect, error mapping) | `frontend/src/**/*.test.ts` (vitest) | yes |
| Frontend static checks | ESLint, TypeScript with generated route types, production build | `npm run lint`, `npm run typecheck`, `npm run build` | yes |
| End-to-end | The full responder flow in Chromium against a real backend, failing on any broken stylesheet or script | `frontend/e2e/smoke.mjs` | yes |
| End-to-end edge cases | Unknown/malformed ids, 404 route, server-side validation, stale-page conflict (409), invalid filters, backend outage | `frontend/e2e/edge-cases.mjs` | yes |
| Containers | Both Docker images build | `docker build` steps in both workflows | yes |
| Load | Lifecycle and analysis throughput/latency regressions | `load-tests/k6/*.js` | no (manual) |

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
k6 run load-tests/k6/incident-lifecycle.js
k6 run load-tests/k6/incident-analysis.js
```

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
| Incident page 404 after restarting the backend | Storage is in memory; re-seed with `node scripts/seed-demo.mjs`. |
| Analyses show `FALLBACK` with a reason | Claude was unavailable, timed out, refused or returned output that failed validation. The reason names which; see `docs/architecture/ai-analysis.md`. |
| `analysis/status` says rule-based although a key is set | `OPSPILOT_AI_PROVIDER` must be `anthropic`; the key alone does not enable the provider. |
| Strange `ClassNotFoundException` from a running jar | The jar was rebuilt underneath the running JVM by `./mvnw package/verify`. Restart it, or run a copy of the jar. |
| Dashboard renders without any styling | An older dashboard process (shown as `next-server` in `ps`) is still bound to the port and references assets from a previous build. Stop it and start the current build. The smoke test fails on this. |
