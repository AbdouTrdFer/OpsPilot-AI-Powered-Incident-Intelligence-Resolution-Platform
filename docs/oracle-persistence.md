# Oracle persistence: setup and project context

Implemented on 2026-12-05. See [ADR 0003](adr/0003-oracle-persistence.md) for design choices and tradeoffs.

## What changed

The Java backend now stores services, incidents, active signal mappings, signal evidence, and idempotency receipts in Oracle. Spring JDBC replaces the production in-memory repositories; the old map implementations exist only as unit-test fixtures. The Go collector continues using the same HTTP contract.

Flyway applies `V1__create_services_and_incidents.sql` and `V2__create_signal_history_and_receipts.sql` on startup and records their checksums in `flyway_schema_history`. Startup fails if the database is unavailable or migrations fail.

A database transaction saves each ingestion result atomically. A database row lock serializes ingestion across backend instances. Retries after a backend restart return the stored result, and a reused key with a different request is rejected. Recovery remains recorded evidence and does not resolve an incident.

## Start locally

Requirements: Java 17+, Docker with Linux containers, and enough memory for Oracle Free. The database image is pinned to `gvenzl/oracle-free:23.26.4-slim-faststart` (Oracle AI Database Free 26ai).

1. Copy the root `.env.example` to `.env`. Set a strong `OPSPILOT_DB_PASSWORD`. Set `OPSPILOT_DB_USERNAME=opspilot` or leave that optional Compose value empty. Set the collector API key to your own local secret.
2. From the repository root run `docker compose up -d --wait oracle`.
3. In the backend terminal, set `OPSPILOT_DB_PASSWORD` to the same value. Set `OPSPILOT_COLLECTOR_API_KEY` too. The defaults are user `opspilot` and URL `jdbc:oracle:thin:@//localhost:1521/FREEPDB1`; override them with `OPSPILOT_DB_USERNAME` and `OPSPILOT_DB_URL` when needed.
4. Start Java: `cd backend; ./mvnw.cmd spring-boot:run` on Windows, or `./mvnw spring-boot:run` on Unix.
5. Register a service and start the Go collector as described in the [README](../README.md).

Compose reads the root `.env` automatically. Java launched from a terminal does not: configure environment variables in that terminal or your IDE. Leave optional variables unset instead of exporting empty values. Never commit the real `.env`.

Oracle creates the application user on the first initialization only. Changing the password in `.env` does not rotate an existing user's password. The backend uses the application user, never SYS or SYSTEM.

The database port is bound only to localhost. The named `oracle-data` volume preserves data when the container is recreated. `docker compose down` retains it; adding `--volumes` deletes the database and must be an intentional reset. A volume is not a backup.

## Schema and code map

| Component | Location |
| --- | --- |
| Domain tables, constraints, indexes | `backend/src/main/resources/db/migration/` |
| Service storage | `servicecatalog/JdbcMonitoredServiceRepository.java` |
| Incident storage | `incident/JdbcIncidentRepository.java` |
| Evidence, active mappings, receipts | `signals/JdbcSignalRepository.java` |
| Atomic ingestion transaction | `signals/SignalApplicationService.java` |
| Local Oracle volume and health check | root `compose.yml` |
| H2 and Oracle CI jobs | `.github/workflows/backend-ci.yml` |

Java paths in the table are relative to `backend/src/main/java/com/opspilot/`.

Existing prototype data cannot be migrated automatically because the former stores were process memory. Start with an empty application schema and register services again. There are no destructive migration statements in V1 or V2.

## Tests

From `backend/`, run `./mvnw.cmd verify` on Windows or `./mvnw verify` on Unix. Tests use a test-only H2 database in Oracle mode by default; production configuration always requires Oracle.

For an actual Oracle run, point these variables at a **dedicated test schema**, then run the same command:

- `OPSPILOT_TEST_DB_URL`: Oracle JDBC URL
- `OPSPILOT_TEST_DB_USERNAME`: test schema user
- `OPSPILOT_TEST_DB_PASSWORD`: test schema password

Tests insert synthetic data and include a resolution update. Never point them at a production schema. The CI Oracle job creates a fresh container and random credentials, then discards it after the run.

Coverage added:

- concurrent replays produce one incident and one evidence event;
- distinct concurrent keys for one target share its active incident;
- failure at the final receipt insert rolls back the entire ingestion;
- services, incidents, evidence, active mappings, and ignored/replayed receipts survive application-context restart;
- different payloads cannot reuse a persisted key;
- large Unicode evidence and nanosecond timestamps round-trip;
- foreign keys reject orphaned incidents;
- resolved targets can open a new incident without rewriting old receipts;
- V1-to-V2 upgrade preserves data, and a second migration run is a no-op.

The upgrade-path unit test explicitly uses an isolated H2 schema. The Oracle job verifies fresh migrations and application restart on the real engine.

## Verification record

On 2026-12-06, a clean local Maven build passed 33 tests with no failures, errors, or skips and produced the application JAR. This run used H2 Oracle mode. Docker Compose configuration validation and Git whitespace checks also passed. A local Oracle run is unavailable because this machine has no running Docker engine; real Oracle verification runs in GitHub Actions.

On 2026-12-07, the first Oracle CI result exposed a test portability issue: Oracle's deliberate oversized-key failure was translated to `UncategorizedSQLException`, whereas H2 returned `DataIntegrityViolationException`. The rollback test now checks the common Spring `DataAccessException`, underlying JDBC exception, and affected column, while retaining the rollback and successful retry assertions. All 33 local tests passed again after this correction.

A second run showed that the Oracle driver nests its own diagnostic beneath `SQLException`. The assertion was refined to check the immediate JDBC cause, and all six local persistence integration tests passed. [Backend CI run 47910071256](https://github.com/AbdouTrdFer/OpsPilot-AI-Powered-Incident-Intelligence-Resolution-Platform/actions/runs/47910071256), for commit `329b6dd`, then passed both the standard build and the Oracle job on 2026-12-07: 33 tests, zero failures, errors, or skips in the Oracle job. This includes real Oracle rollback, concurrency, application-context restart, fresh migrations, CLOB evidence, and timestamp checks. The isolated V1-to-V2 upgrade test still uses H2 as described above.

## Remaining limits

The ingestion lock serializes signals and is a throughput limit. Receipts and evidence currently grow without a retention policy. Database backups, production credential separation, and database-container restart/restore drills remain operational work. The restart test recreates the Java application and datasource, not the Oracle server process.

The collector queue is still in memory and can lose signals on a crash or queue overflow. Incident list/update endpoints, user authentication, dashboard, runbooks, and AI remain future work. The next functional milestone is incident listing and lifecycle transitions with resolution notes.
