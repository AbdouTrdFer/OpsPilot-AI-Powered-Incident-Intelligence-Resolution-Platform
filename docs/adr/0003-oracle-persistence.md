# ADR 0003: Oracle persistence with JDBC and Flyway

- Status: Accepted
- Date: 2026-12-05

## Context

Services, incidents, active signal mappings, evidence, and idempotency receipts previously lived in Java memory. Restarting the backend lost all of them. Persisting only incidents would still allow a retried collector request to create duplicates.

## Decision

Use Oracle AI Database Free 26ai, with local and CI image `gvenzl/oracle-free:23.26.4-slim-faststart`. Use Spring JDBC with the existing domain records and repository interfaces. Flyway owns schema creation and upgrades. Spring Boot manages the JDBC driver and Flyway dependency versions.

JDBC keeps SQL explicit and avoids introducing ORM entities alongside the small existing domain. H2 is a test dependency only. Production startup requires Oracle; there is no fallback to in-memory repositories.

- V1 creates monitored services and incidents with foreign keys and enum checks.
- V2 creates active signal mappings, ordered evidence, idempotency receipts, and an ingestion lock row.
- UUIDs use readable strings; timestamps use `TIMESTAMP(9) WITH TIME ZONE`.
- Evidence and original requests use CLOB JSON to support payloads beyond Oracle's ordinary VARCHAR2 limit.
- Blank optional descriptions normalize to null, consistent with Oracle's empty-string behavior.

Signal ingestion is a single transaction. It first locks a dedicated database row, then checks the receipt, resolves the active incident, and writes incident/evidence/receipt together. The lock protects ingestion across backend instances and releases on commit or rollback. The database also enforces unique receipt keys and active target keys.

## Consequences

The single ingestion lock deliberately preserves the prototype's serial processing model. It prioritizes correctness but limits throughput; partitioned locking is a future optimization that needs concurrency tests. Ingestion has a 15-second transaction timeout.

Receipts and evidence have no automatic retention policy. Do not delete receipts independently without defining the replay guarantee. Recovery signals remain evidence; this change adds no automatic resolution or public lifecycle endpoint.

Flyway validates applied checksums on startup. Clean and automatic baseline are disabled. Applied migrations are immutable; upgrades require new numbered scripts. Oracle DDL can commit independently, so failed upgrades require inspection rather than blind retries or automatic repair.

Local fast tests use H2 Oracle mode. A separate CI job runs the persistence and API suite on Oracle. H2 results alone are not Oracle compatibility evidence.

The application schema owns its tables and runs migrations for this development milestone. Before production deployment, separate migration credentials from runtime DML credentials and add backups, restore drills, and a tested Oracle upgrade procedure.

## References

- [Spring Boot database initialization](https://docs.spring.io/spring-boot/how-to/data-initialization.html)
- [Flyway Oracle module and driver](https://documentation.red-gate.com/flyway/reference/database-driver-reference/oracle-database)
- [Oracle Free container configuration](https://github.com/gvenzl/oci-oracle-free)
