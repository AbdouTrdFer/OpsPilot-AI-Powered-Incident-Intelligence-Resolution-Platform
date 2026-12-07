# OpsPilot

OpsPilot is a learning project for incident detection and investigation. The repository has two separate applications:

```text
backend/    Java 17 + Spring Boot: services, incidents, and signal ingestion
collector/  Go: configured HTTP/TCP probes and signal delivery
docs/       Architecture decisions and API contract
```

The Java backend owns incident creation, deduplication, and lifecycle. The Go collector measures target health and reports state changes. See [ADR 0002](docs/adr/0002-go-collector.md).

## Current status

- Register a monitored service and create or retrieve incidents through the Java API.
- Send a `PROBE_FAILURE` or `RECOVERY` signal to `/api/v1/signals` using an API key. The same `Idempotency-Key` returns the original result. Signal evidence is available at `/api/v1/incidents/{id}/signals`.
- The Go collector probes configured HTTP or TCP targets and emits signals on degraded, down, and recovery transitions. It retries temporary delivery failures while running.

Services, incidents, signal evidence, deduplication mappings, and idempotency receipts are stored in Oracle with Flyway migrations. The collector queue is still in memory. There is no dashboard, user login, incident lifecycle update endpoint, or AI component yet.

See [Oracle persistence setup and context](docs/oracle-persistence.md) for the latest milestone and [collector delivery context](docs/project-context.md) for the earlier Go improvement.

## Run locally

Requirements: Java 17 or later, Go 1.23 or later, and Docker with Linux containers. Use two application terminals from the repository root.

1. Follow [Oracle setup](docs/oracle-persistence.md#start-locally): set the database password in a local `.env`, run `docker compose up -d --wait oracle`, and export the same password in the Java terminal.
2. Set `OPSPILOT_COLLECTOR_API_KEY` to the same nonempty secret in both application terminals. Start Java: `cd backend; ./mvnw.cmd spring-boot:run` on Windows or `cd backend && ./mvnw spring-boot:run` on Unix. Flyway applies pending migrations before startup completes.
3. Register a service with `POST http://localhost:8080/api/v1/services` and body `{"name":"local-demo"}`. Copy the returned `id`.
4. Copy `collector/config.example.json` to `collector/config.json`, replace `service_id` with that ID, and set `address` to a target you control.
5. Start Go: `cd collector; go run ./cmd/opspilot-collector -config config.json`.

Make the target return a non-200 response to generate a signal. See [the signal contract](docs/api/signals.md).

## Verify

- Java: `cd backend; ./mvnw.cmd verify` (Windows) or `./mvnw verify` (Unix). Local tests default to H2; the separate Oracle CI job runs the same persistence/API suite on Oracle.
- Go: `cd collector; gofmt -w .; go vet ./...; go test -race ./...`.

Next milestone: incident listing and lifecycle transitions with resolution notes. The architecture decisions in `docs/adr/` describe the product direction; they do not imply that every planned feature exists today.
