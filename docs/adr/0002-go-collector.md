# ADR 0002: Introduce a Go synthetic probe collector

- Status: Accepted for the current prototype
- Date: 2026-11-29

## Context

OpsPilot needs a small component to probe monitored systems. Probing is I/O heavy and must run separately from the incident API. The existing Spring Boot backend owns the incident domain and has in-memory persistence.

## Decision

Add `collector/` as an independent Go module. Its configuration lists target URLs or TCP addresses and existing service IDs. One goroutine probes each target. A state machine emits signals on degraded, down, and recovery transitions. The collector sends signals over HTTP to Spring Boot with an API key and idempotency key. The backend owns incident creation, deduplication, evidence, and resolution decisions.

The initial configuration format is strict JSON from the Go standard library. This keeps the learning code and dependency graph small. The API key comes only from the environment. In-memory buffering is bounded. The collector retries transient delivery failures while running, in signal order, with the original idempotency key. Permanent API rejections are logged and skipped. Queued signals can still be lost when the process exits or the queue fills; the final flush lasts at most five seconds. This is a prototype limitation.

## Consequences

- The project has two independent builds and CI jobs.
- The backend and collector must keep the versioned signal contract compatible.
- No collector database access, AI logic, automatic resolution, broker, or Kubernetes operator.
- At adoption, the in-memory backend could not coordinate multiple instances. [ADR 0003](0003-oracle-persistence.md) subsequently replaced those stores with Oracle transactions and database locking.
