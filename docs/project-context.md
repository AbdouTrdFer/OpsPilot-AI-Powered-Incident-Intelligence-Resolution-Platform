# Project context: collector delivery

This note records the collector delivery improvement made on 2026-11-29. It is a historical snapshot. Backend storage was subsequently replaced by Oracle; see [the 2026-12-05 persistence context](oracle-persistence.md) for the current architecture.

## Current architecture

```text
collector/config.json
  -> one Go probe goroutine per HTTP or TCP target
  -> state machine (OK, DEGRADED, DOWN)
  -> bounded in-memory signal channel (100 entries)
  -> ordered HTTP delivery to POST /api/v1/signals
  -> Spring Boot signal ingestion and in-memory incident domain
```

The Go module lives in `collector/`; the Java application lives in `backend/`. The collector reports state transitions and owns no incident business rules. The backend checks the API key, uses the idempotency key to replay the original result, and owns incident creation and evidence. See [signal API](api/signals.md) and [Go collector decision](adr/0002-go-collector.md).

## Change made in this step

Previously, the collector discarded a signal when one short HTTP retry cycle failed. An outage of the backend could therefore hide a failure transition until the target changed state again.

The delivery loop now keeps the oldest signal and retries temporary failures while the collector runs. A retry uses the same signal object and idempotency key. The loop delivers later transitions only after the earlier one succeeds or the backend permanently rejects it. HTTP 408 and 429 are treated as temporary responses; other responses below 500, except the expected 202, are permanent rejections. Permanent rejections are logged with the request ID and status code, then skipped so the queue can continue.

On interrupt or termination, probes stop and the collector gives queued signals up to five seconds to flush. The deadline also cancels an active HTTP request. The queue remains bounded at 100 entries; a full queue drops the new signal and logs a cumulative drop count.

## Code map

| Path | Responsibility |
| --- | --- |
| `collector/cmd/opspilot-collector/main.go` | Starts probes, builds signals, owns queue and shutdown deadline. |
| `collector/cmd/opspilot-collector/delivery.go` | Sends queued signals in order and retries temporary failures. |
| `collector/internal/client/client.go` | Sends HTTP requests, applies short retries, classifies permanent rejections. |
| `collector/internal/state/state.go` | Turns probe results into state transitions. |
| `backend/src/main/java/com/opspilot/signals/` | Validates and ingests signals in Spring Boot. |

## Verification

Run from `collector/`:

```text
gofmt -l .
go vet ./...
go test ./...
```

The focused tests cover retry order and stable idempotency keys, permanent rejection handling, cancellation with an open queue, and HTTP client headers/retry behavior. GitHub Collector CI additionally runs `go test -race ./...` on a Linux runner when collector files are pushed.

Local verification on 2026-11-29 with Go 1.27.4 on Windows: `gofmt` completed, `go vet ./...` passed, and `go test ./...` passed for every collector package. The race detector was not run locally because this Windows environment has no C compiler; it remains a CI check for a future push.

## Limits and next step

This is an in-memory queue. A process crash, exhausted five-second shutdown flush, or full queue can still lose signals. A permanent rejection also loses that signal; inspect the log and correct the configuration or API contract. Retries are serial, so one unavailable backend pauses delivery of later signals and can fill the queue. No disk spool, metrics endpoint, or durable backend persistence exists yet.

The next broad milestone remains Oracle persistence with versioned migrations for the Java backend. A later collector reliability step can add a durable local spool and delivery metrics if the prototype needs recovery across restarts.
