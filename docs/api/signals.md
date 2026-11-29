# Signal API (prototype)

`POST /api/v1/signals` accepts JSON with `X-API-Key` and `Idempotency-Key` headers. Set `OPSPILOT_COLLECTOR_API_KEY` on both processes. The same idempotency key and request returns the original response for the lifetime of the backend process. Reusing a key with a different request returns `400 Bad Request`.

```json
{
  "serviceId": "existing-service-uuid",
  "source": "opspilot-collector",
  "kind": "PROBE_FAILURE",
  "dedupeKey": "http:local-demo",
  "observedAt": "2026-11-29T14:02:11Z",
  "summary": "http probe for local-demo is DOWN",
  "evidence": {"target": "http://localhost:8081/health", "statusCode": 503, "latencyMs": 12}
}
```

Kinds: `PROBE_FAILURE`, `LATENCY_BREACH`, `RECOVERY`. Success is `202 Accepted` with `{ "incidentId": "uuid", "action": "CREATED" | "EVIDENCE_ADDED" | "IGNORED" }`. `RECOVERY` adds evidence to an active incident and never resolves it. Fetch evidence with `GET /api/v1/incidents/{id}/signals`.

The current stores are in memory, so events and idempotency entries disappear on restart. Request and evidence size limits, durable transactional deduplication, and proper service accounts are future work before production use.
