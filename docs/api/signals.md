# Signal API (prototype)

`POST /api/v1/signals` accepts JSON with `X-API-Key` and `Idempotency-Key` headers. Set `OPSPILOT_COLLECTOR_API_KEY` on both processes. The same idempotency key and request returns the original response, including after backend restarts, while the receipt remains in Oracle. Reusing a key with a different request returns `400 Bad Request`.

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

Oracle stores evidence, active mappings, and receipts in the same transaction as incident creation. A database lock protects concurrent ingestion. There is no receipt expiration policy yet. Request/evidence body size limits and proper service accounts remain future work before production use. See [persistence context](../oracle-persistence.md).
