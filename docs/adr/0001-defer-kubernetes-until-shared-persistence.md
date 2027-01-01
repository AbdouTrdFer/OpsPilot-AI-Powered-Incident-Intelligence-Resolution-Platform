# ADR 0001: Defer Kubernetes until shared persistence

- Status: Accepted
- Date: 2026-11-18
- Update 2026-12-31: criteria 1 to 5 below are met by [ADR 0004](0004-oracle-persistence.md) and [ADR 0005](0005-sessions-and-roles.md)

## Context

OpsPilot currently stores services, incidents, and lifecycle events in process-local memory. Running multiple replicas would give each replica a different dataset. A load balancer could route consecutive requests for the same incident to different replicas, producing incorrect not-found responses and incomplete timelines.

Kubernetes would demonstrate deployment mechanics, but it would not make the current application safely scalable. It would also introduce manifests, ingress, rollout, and cluster operations before the product has durable data, authentication, or a deployment target.

## Decision

Do not add Kubernetes, an API gateway, or Nginx to the MVP yet.

Prepare the application for future orchestration by providing:

- a reproducible non-root container image;
- read-only runtime filesystem and dropped Linux capabilities in local Compose;
- liveness and readiness probes;
- graceful shutdown;
- bounded API pagination;
- request correlation identifiers;
- automated build and integration tests; and
- a repeatable lifecycle load test.

Introduce Kubernetes only after shared Oracle persistence is implemented and the service can run as interchangeable stateless replicas.

## Readiness criteria for orchestration

Before adding Kubernetes:

1. all durable state lives in Oracle or another explicitly approved shared store;
2. database migrations run safely as part of deployment;
3. authentication is stateless or backed by a shared session store;
4. concurrent updates use transactions and optimistic locking;
5. readiness reflects database connectivity;
6. application metrics expose latency, traffic, errors, and saturation;
7. container images are versioned and published by CI; and
8. a deployment environment and rollback strategy are documented.

## Consequences

The backend can be built and run consistently in a container today, but horizontal scaling is intentionally unsupported while repositories remain in memory.

The next infrastructure milestone is Oracle persistence with versioned migrations. After that, load balancing, replicas, rate limiting, distributed caching, and Kubernetes can be evaluated with meaningful correctness and performance tests.

## Sequencing other platform concepts

| Concept | Timing | Reason |
| --- | --- | --- |
| Pagination, health probes, graceful shutdown, correlation IDs, load tests | Now | Useful for one instance and required later |
| Exponential backoff | At external-call boundaries | The load-test readiness client demonstrates bounded backoff; production retries need a real dependency boundary |
| Stateless replicas and load balancing | After Oracle persistence | Replicas must observe shared durable state |
| Rate limiting | After identity and ingress design | Limits need a stable client identity and a shared policy |
| Distributed caching | After profiling persisted queries | Cache only measured bottlenecks with explicit invalidation |
| Webhooks | After transactions and an outbox | Reliable delivery needs signatures, retries, idempotency, and durable delivery state |
| API gateway or Nginx | When multiple deployable services exist | A single backend does not justify an extra routing tier |
| CDN | With the frontend and static assets | The current JSON API is not a useful CDN target |
| Kubernetes | After the readiness criteria above | Avoid scaling an incorrect process-local architecture |
