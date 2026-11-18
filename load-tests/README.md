# Load testing

The k6 scenario exercises the complete incident lifecycle under controlled concurrent traffic:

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

Run the default one-minute scenario from another terminal:

```bash
k6 run load-tests/k6/incident-lifecycle.js
```

To target another environment:

```bash
BASE_URL=https://example.internal k6 run load-tests/k6/incident-lifecycle.js
```

The thresholds are regression guards, not production capacity claims. Run tests against an isolated environment and record the host resources, application version, dataset, and k6 parameters before comparing results.

The current in-memory repositories make this a single-instance baseline. Meaningful horizontal-scaling tests must wait until shared Oracle persistence replaces process-local state.
