# ADR 0004: Oracle persistence with JDBC and Flyway

- Status: Accepted
- Date: 2026-12-31
- Implements the "shared persistence" precondition of [ADR 0001](0001-defer-kubernetes-until-shared-persistence.md)

## Context

Services, incidents, timelines, evidence, runbooks and analyses lived in process memory. A restart
lost the audit history, and a second backend replica would have shown different data. Two responders
changing the same incident at the same moment could also silently overwrite each other.

An earlier prototype on the `feature/incident-domain` branch had already proven Oracle, Spring JDBC
and Flyway together. This decision carries that approach over to the current domain model.

## Decision

**Oracle AI Database is the system of record**, pinned to `gvenzl/oracle-free:23.26.4-slim-faststart`
locally and in CI.

**Spring JDBC behind the existing repository interfaces.** The domain objects are immutable records
with their own behavior. JPA would need a second, mutable entity model and hide the SQL; the queries
here are few and simple.

**Flyway owns the schema.** Migrations run at startup, are immutable once applied, and `clean` is
disabled. An application that cannot reach or migrate its database does not start.

**Optimistic locking for updates.** Incidents and runbooks carry a `version`. An update is
`UPDATE … WHERE id = ? AND version = ?`; if it matches no row, someone else was faster and the API
answers `409 Conflict` with "reload and try again". Nothing is overwritten silently, and no database
lock is held while a human thinks. Evidence, notes and timeline entries are append-only and never
conflict.

**One transaction per use case.** A status change and its timeline entry commit together or not at
all. A model call can take a minute or more, so analyses run *outside* a transaction and only the
finished record is written in one.

**Filtering and paging happen in SQL**, not in application memory.

**Schema choices**

| Choice | Reason |
| --- | --- |
| UUIDs as `VARCHAR2(36 CHAR)` | Readable in SQL clients and logs; `RAW(16)` would save space that does not matter at this scale |
| `TIMESTAMP(9) WITH TIME ZONE`, written in UTC | Keeps the full precision of `Instant`, independent of server zones |
| `CLOB` for text above 1000 characters | `VARCHAR2` is limited to 4000 *bytes*; accented text reaches that much sooner than 4000 characters |
| Analysis results as JSON documents | An immutable audit snapshot that is always read whole; everything that is filtered on is a normal column |
| Blank optional text becomes `NULL` | Oracle treats `''` as `NULL`; normalising first keeps the `POST` response equal to a later `GET` |

**H2 for development only.** The `local` profile and the default test run use H2 in Oracle mode with
the same adapters and migrations, so contributors can work without Docker. H2 is never selected
implicitly: without the profile, OpsPilot requires Oracle credentials and refuses to start.

## Verification

`PersistenceContractTests` holds the guarantees: exact round trips, ordering, paging, eight
simultaneous transitions of which exactly one wins, stale updates rejected, rollback of a
half-finished change, and two application instances sharing state. The same assertions run on H2 and,
through Testcontainers, on real Oracle. CI additionally runs the *entire* backend suite on Oracle.

## Consequences

- Restarts keep data, and several backend replicas can share one database.
- Readiness now depends on the database, so a replica without a connection receives no traffic;
  liveness does not, so an outage does not cause a restart loop.
- An unreachable database is reported as `503` with a retry hint instead of a generic `500`.
- Similar-incident search still loads all resolved incidents to rank them. That is fine for thousands
  of incidents; Oracle AI Vector Search is the planned replacement.

## Not covered

- Backups, restore drills and a retention policy.
- Separate credentials for migrations and for the running application.
- Oracle DDL commits implicitly, so a migration that fails halfway needs manual inspection.

## Alternatives considered

| Option | Why not |
| --- | --- |
| PostgreSQL | Equally capable, but Oracle is a stated goal of the project and enables Oracle AI Vector Search |
| Spring Data JPA | A parallel entity model for little gain; explicit SQL is easier to review here |
| Pessimistic locking (`SELECT … FOR UPDATE`) | Serialises readers who intend to write; conflicts are rare and cheap to retry |
| Keeping in-memory storage as a fallback | Silent data loss would look like success |
