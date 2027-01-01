# API reference

All endpoints are under `http://localhost:8080` by default and exchange JSON. The live OpenAPI
document is served at `/v3/api-docs` and Swagger UI at `/swagger-ui.html` (disable both in
production with `OPSPILOT_API_DOCS_ENABLED=false`).

## Conventions

- **Identifiers** are UUIDs. A malformed identifier returns `400 Invalid request parameter`.
- **Errors** use [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details
  (`application/problem+json`) with `title`, `detail`, `status` and `instance`. Validation errors
  list every rejected field in `detail` (for example
  `severity: severity is required; title: title is required`); parameter errors add a `parameter`
  property. Unexpected failures never include stack traces.
- **Authentication**: every endpoint except sign-in, health and the API description needs
  `Authorization: Bearer <token>`. A missing, unknown or expired token returns `401`; a role that does
  not allow the action returns `403`.
- **Conflicts**: if two people change the same incident, runbook or user at once, the second one gets
  `409 Concurrent update`. Nothing was overwritten: reload and decide again.
- **Outages**: `503 Storage unavailable` means the database cannot be reached and nothing was written.
- **Correlation**: send `X-Request-Id` to trace a request through the logs; the response echoes it
  (one is generated when absent).
- **Timestamps** are ISO-8601 UTC instants.
- **Creation** returns `201 Created` with a `Location` header.

## Roles

| | `VIEWER` | `RESPONDER` | `ADMIN` |
| --- | --- | --- | --- |
| Read services, incidents, evidence, analyses, runbooks | ✓ | ✓ | ✓ |
| Create and update incidents, evidence, notes, analyses, reviews, runbooks | | ✓ | ✓ |
| Register services, manage users | | | ✓ |

## Endpoints

### Sign-in and users

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/v1/auth/login` | Exchange `username` and `password` for a `token`, its `expiresAt` and the `user` |
| `GET` | `/api/v1/auth/me` | The signed-in user |
| `POST` | `/api/v1/auth/logout` | End the current session immediately |
| `GET` | `/api/v1/users` | List users (`ADMIN`) |
| `POST` | `/api/v1/users` | Create a user (`ADMIN`): `username` (3–50 letters, digits, `.`, `_`, `-`; not case-sensitive), `password` (12–72), `role`, optional `displayName` |
| `PATCH` | `/api/v1/users/{id}` | Change `role`, `enabled` or `password` (`ADMIN`); omitted properties stay as they are |

A new password or `enabled: false` ends all of that user's sessions. Administrators cannot change their own
role or disable themselves (`409`).

### Service catalog

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/v1/services` | Register a monitored service (`name` ≤ 100, `description` ≤ 500) |
| `GET` | `/api/v1/services` | List services, alphabetically |
| `GET` | `/api/v1/services/{id}` | Retrieve a service |

### Incidents

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/v1/incidents` | Create an incident (`serviceId`, `title` ≤ 150, `description` ≤ 1000, `severity`) |
| `GET` | `/api/v1/incidents` | List incidents, newest first. Query: `page` (0), `size` (20, max 100), `serviceId`, `status`, `severity` |
| `GET` | `/api/v1/incidents/{id}` | Retrieve an incident |
| `PATCH` | `/api/v1/incidents/{id}/status` | Advance the lifecycle `OPEN → INVESTIGATING → RESOLVED`; resolving requires `resolutionSummary` (≤ 4000) |
| `POST` | `/api/v1/incidents/{id}/notes` | Add an investigation note (`note` ≤ 2000) to the timeline |
| `GET` | `/api/v1/incidents/{id}/events` | Timeline: `CREATED`, `STATUS_CHANGED`, `NOTE_ADDED`, `EVIDENCE_ADDED`, `ANALYSIS_GENERATED`, `ANALYSIS_REVIEWED`. `actor` is the username behind the entry |

Severities: `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`. Invalid transitions return `409 Conflict`.

### Alert webhook

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/v1/webhooks/alertmanager` | Receive an Alertmanager or Grafana notification (at most 500 alerts). Opens incidents, attaches evidence, and returns an `outcome` and `incidentId` per alert |

This endpoint accepts only `Authorization: Bearer <OPSPILOT_WEBHOOK_TOKEN>`, not user sessions. See
[alerting.md](alerting.md) for the setup, the mapping and the outcomes.

### Evidence

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/v1/incidents/{incidentId}/evidence` | Attach evidence: `type`, `content` (≤ 4000), optional `source` (≤ 100) and `observedAt` (not in the future) |
| `GET` | `/api/v1/incidents/{incidentId}/evidence` | List evidence in observation order |

Evidence types: `ALERT`, `LOG`, `METRIC`, `TRACE`, `DEPLOYMENT`, `CONFIG_CHANGE`, `OTHER`.
The API also accepts evidence after resolution, for post-incident review; the dashboard only offers
the form while the incident is active.

### Runbooks

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/v1/runbooks` | Create a runbook: `title` ≤ 150, `steps` ≤ 10000, optional `serviceId` (null = all services), `symptoms` ≤ 2000, up to 20 `tags` (normalized to lowercase) |
| `GET` | `/api/v1/runbooks` | List runbooks. Query: `serviceId` (includes cross-service runbooks), `tag` |
| `GET` | `/api/v1/runbooks/{id}` | Retrieve a runbook |
| `PUT` | `/api/v1/runbooks/{id}` | Revise a runbook |

### Retrieval

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/v1/incidents/{incidentId}/similar?limit=5` | Resolved incidents ranked by TF-IDF cosine similarity (min score 0.15, `limit` 1–20) |
| `GET` | `/api/v1/incidents/{incidentId}/runbook-recommendations?limit=5` | Applicable runbooks ranked by similarity (min score 0.10, `limit` 1–20) |

### AI analysis

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/v1/analysis/status` | Active provider, model, prompt version and whether an LLM is enabled |
| `POST` | `/api/v1/incidents/{incidentId}/analyses` | Generate an analysis (synchronous; seconds with Claude, milliseconds rule-based) |
| `GET` | `/api/v1/incidents/{incidentId}/analyses` | List analyses for an incident, newest first |
| `GET` | `/api/v1/analyses/{analysisId}` | Retrieve one analysis |
| `PUT` | `/api/v1/analyses/{analysisId}/feedback` | Record the responder's review: `verdict` (`ACCEPTED`, `PARTIALLY_HELPFUL`, `REJECTED`), optional `comment` ≤ 1000 |

See [architecture/ai-analysis.md](architecture/ai-analysis.md) for how analyses are produced.

### Operations

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/actuator/health` | Overall health |
| `GET` | `/actuator/health/liveness` | Liveness probe |
| `GET` | `/actuator/health/readiness` | Readiness probe |

Only the health endpoints are exposed over HTTP. Analysis meters (`opspilot.analysis.runs`,
`.latency`, `.tokens`, `.feedback`) and `opspilot.alerts.received` are registered with Micrometer; expose them deliberately, for
example with `MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE=health,metrics` on a private management
network.

## Walkthrough: from incident to analysis

```bash
API=http://localhost:8080
PASSWORD="$(sed -n 's/^OPSPILOT_ADMIN_PASSWORD=//p' .env)"

TOKEN=$(curl -s -X POST $API/api/v1/auth/login -H 'Content-Type: application/json' \
  -d "{\"username\":\"admin\",\"password\":\"$PASSWORD\"}" | jq -r .token)
curl() { command curl -H "Authorization: Bearer $TOKEN" "$@"; }   # sign every call below

SERVICE=$(curl -s -X POST $API/api/v1/services -H 'Content-Type: application/json' \
  -d '{"name":"checkout-api","description":"Cart checkout"}' | jq -r .id)

curl -s -X POST $API/api/v1/runbooks -H 'Content-Type: application/json' -d "{
  \"serviceId\":\"$SERVICE\",\"title\":\"Database connection pool exhaustion\",
  \"symptoms\":\"HikariPool connection timeouts, 5xx on writes\",
  \"steps\":\"1. Check pool metrics\n2. Roll back recent deploys\",\"tags\":[\"database\"]}"

INCIDENT=$(curl -s -X POST $API/api/v1/incidents -H 'Content-Type: application/json' -d "{
  \"serviceId\":\"$SERVICE\",\"title\":\"Checkout connection timeouts after deploy\",
  \"severity\":\"CRITICAL\"}" | jq -r .id)

curl -s -X POST $API/api/v1/incidents/$INCIDENT/evidence -H 'Content-Type: application/json' \
  -d '{"type":"LOG","source":"loki","content":"HikariPool-1 - Connection is not available, request timed out after 30000ms"}'

curl -s $API/api/v1/incidents/$INCIDENT/runbook-recommendations | jq '.[].title'

ANALYSIS=$(curl -s -X POST $API/api/v1/incidents/$INCIDENT/analyses)
echo "$ANALYSIS" | jq '{outcome, hypotheses: [.hypotheses[] | {statement, confidence, citations}]}'

curl -s -X PUT $API/api/v1/analyses/$(echo "$ANALYSIS" | jq -r .id)/feedback \
  -H 'Content-Type: application/json' -d '{"verdict":"ACCEPTED","comment":"Matched the root cause"}'
```

`scripts/seed-demo.mjs` loads a richer dataset in one command.

## Example analysis response (rule-based)

```json
{
  "id": "73b01f6e-6515-4277-a2c1-686ad1b40e0d",
  "incidentId": "7c34db0a-1d26-49ce-b40b-d437dd848cb2",
  "disclaimer": "AI-assisted hypotheses for human validation. Verify against the cited evidence before acting.",
  "provider": "rule-based",
  "model": null,
  "promptVersion": "rules-v1",
  "outcome": "GENERATED",
  "fallbackReason": null,
  "summary": "Rule-based analysis of 2 evidence item(s), 0 note(s), 1 similar incident(s), and 1 runbook(s) produced 1 hypothesis(es).",
  "hypotheses": [
    {
      "statement": "Memory exhaustion in the affected service",
      "confidence": 0.4,
      "rationale": "Matching signals found in E2.",
      "citations": ["E2"]
    }
  ],
  "nextSteps": [
    {
      "action": "Follow runbook R1: JVM heap pressure and long GC pauses",
      "reason": "Runbook symptoms match this incident.",
      "citations": ["R1"]
    }
  ],
  "sources": [
    { "label": "E2", "kind": "EVIDENCE", "referenceId": "a7a7ae3a-…", "title": "LOG from kubectl", "score": null },
    { "label": "I1", "kind": "SIMILAR_INCIDENT", "referenceId": "a98e5479-…", "title": "Search pods OOMKilled during catalog reindex", "score": 0.19 },
    { "label": "R1", "kind": "RUNBOOK", "referenceId": "550bc849-…", "title": "JVM heap pressure and long GC pauses", "score": 0.27 }
  ],
  "guardrailAdjustments": [],
  "latencyMillis": 0,
  "inputTokens": 0,
  "outputTokens": 0,
  "createdAt": "2026-12-17T18:59:41.112Z",
  "feedback": null
}
```

Citation labels: `E` evidence, `N` note, `I` similar resolved incident, `R` runbook. With Claude
enabled, `provider` is `anthropic`, `model` is the model that served the request, `promptVersion` is
`incident-analysis-v1` and token counts are populated. `outcome: FALLBACK` with a `fallbackReason`
means the model was unavailable or its answer failed validation and the rule-based result was
returned instead.
