# Load testing

Two k6 scenarios are provided:

| Scenario | What it covers |
| --- | --- |
| `k6/incident-lifecycle.js` | Incident creation and the full lifecycle (below) |
| `k6/incident-analysis.js` | Evidence capture, similar-incident search, runbook recommendations and analysis generation |

## Incident lifecycle

The lifecycle scenario exercises the complete incident lifecycle under controlled concurrent traffic:

1. wait for application readiness using bounded exponential backoff;
2. register one monitored service for the test run;
3. create incidents concurrently;
4. transition each incident through investigation and resolution; and
5. verify each lifecycle timeline.

## Run

Start OpsPilot:

```bash
docker compose up --build
```

Run the default one-minute scenario from another terminal. The scripts sign in as the administrator,
so export the password from `.env` first:

```bash
export OPSPILOT_ADMIN_PASSWORD="$(sed -n 's/^OPSPILOT_ADMIN_PASSWORD=//p' .env)"
k6 run load-tests/k6/incident-lifecycle.js
```

To target another environment:

```bash
BASE_URL=https://example.internal k6 run load-tests/k6/incident-lifecycle.js
```

## Incident analysis

```bash
k6 run load-tests/k6/incident-analysis.js
```

Setup registers a service, a runbook and three resolved incidents; each iteration then creates an
incident with log evidence, queries similar incidents and runbook recommendations, and generates an
analysis. Checks assert that retrieval finds matches, that every hypothesis carries citations and
that the disclaimer is present.

The scenario targets the **rule-based** generator. If `GET /api/v1/analysis/status` reports an
enabled LLM provider, setup aborts, because every iteration would be a paid model call; set
`ALLOW_LLM=true` only for a deliberate, budgeted test (and expect the latency threshold to fail,
since model calls take seconds).

Reference run (rule-based, in-memory, 4 VUs for 50 s on a development container, k6 v1.4.2):
769 iterations, 0% failed requests, 100% checks, analysis p95 ≈ 3 ms, retrieval p95 ≈ 4 ms.

Set `K6_NO_USAGE_REPORT=true` to stop k6 from sending anonymous usage statistics.

## Interpreting results

The thresholds are regression guards, not production capacity claims. Run tests against an isolated environment and record the host resources, application version, dataset, and k6 parameters before comparing results.

That reference run predates Oracle persistence, so do not compare new results with it directly. Record a new baseline on the target database before testing several replicas.
