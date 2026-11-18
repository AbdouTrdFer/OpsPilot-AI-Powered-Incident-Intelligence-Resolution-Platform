# OpsPilot

> From incident detection to intelligent resolution.

OpsPilot is an incident intelligence and resolution platform for DevOps engineers, SREs, and software teams. The project is being built incrementally: reliable incident management comes first, followed by evidence retrieval, AI-assisted hypotheses, observability integrations, and cloud deployment.

## Current status

The repository currently contains a tested Spring Boot backend MVP using in-memory repositories. It supports:

- registering and retrieving monitored services;
- creating, listing, and retrieving incidents;
- severity levels: `LOW`, `MEDIUM`, `HIGH`, and `CRITICAL`;
- guarded lifecycle transitions: `OPEN → INVESTIGATING → RESOLVED`;
- mandatory resolution notes for resolved incidents;
- chronological lifecycle audit events;
- RFC 9457-style problem responses for API errors;
- Actuator health checks; and
- GitHub Actions verification on Java 17.

Data is not yet persisted between application restarts. Oracle persistence, authentication, the dashboard, RAG, anomaly detection, and AI-supported investigation are planned—not implemented.

## Architecture direction

The MVP follows a modular-monolith approach:

```text
Next.js dashboard (planned)
          |
          v
Spring Boot application
  - service catalog
  - incident lifecycle
  - runbooks (planned)
  - analysis orchestration (planned)
          |
          v
Oracle Database (planned)
```

This keeps the first product slice simple while preserving module boundaries that can be extracted later when independent scaling or deployment is justified.

## Requirements

- Java 17 or newer
- No system Maven installation is required; the Maven Wrapper is included

## Run locally

On Linux or macOS:

```bash
cd backend
./mvnw spring-boot:run
```

On Windows PowerShell:

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

The API starts at `http://localhost:8080`. Check readiness with:

```bash
curl http://localhost:8080/actuator/health
```

## Verify

```bash
cd backend
./mvnw verify
```

On Windows, use `.\mvnw.cmd verify`. The integration tests start the application on a random port and exercise the public HTTP API.

## API quick start

Register a monitored service:

```bash
curl -X POST http://localhost:8080/api/v1/services \
  -H "Content-Type: application/json" \
  -d '{
    "name": "Payment Service",
    "description": "Processes customer payments"
  }'
```

Create an incident using the returned service ID:

```bash
curl -X POST http://localhost:8080/api/v1/incidents \
  -H "Content-Type: application/json" \
  -d '{
    "serviceId": "<service-id>",
    "title": "Payment API returning 500s",
    "description": "Elevated error rate since 14:02 UTC",
    "severity": "HIGH"
  }'
```

Move the incident into investigation:

```bash
curl -X PATCH http://localhost:8080/api/v1/incidents/<incident-id>/status \
  -H "Content-Type: application/json" \
  -d '{"status": "INVESTIGATING"}'
```

Resolve it with a reusable resolution summary:

```bash
curl -X PATCH http://localhost:8080/api/v1/incidents/<incident-id>/status \
  -H "Content-Type: application/json" \
  -d '{
    "status": "RESOLVED",
    "resolutionSummary": "Restarted the stalled consumer group"
  }'
```

Read the incident timeline:

```bash
curl http://localhost:8080/api/v1/incidents/<incident-id>/events
```

### Endpoints

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/v1/services` | Register a monitored service |
| `GET` | `/api/v1/services/{id}` | Retrieve a monitored service |
| `POST` | `/api/v1/incidents` | Create an incident |
| `GET` | `/api/v1/incidents` | List incidents, newest first |
| `GET` | `/api/v1/incidents/{id}` | Retrieve an incident |
| `PATCH` | `/api/v1/incidents/{id}/status` | Advance the lifecycle |
| `GET` | `/api/v1/incidents/{id}/events` | Read lifecycle events |
| `GET` | `/actuator/health` | Check application health |

## Roadmap

1. Persist services, incidents, and events in Oracle with versioned migrations.
2. Add users, teams, authentication, and role-based access.
3. Build the Next.js incident dashboard.
4. Add runbooks and evidence capture.
5. Introduce evidence-backed similarity search and RAG.
6. Add telemetry ingestion, observability, and OCI deployment.

AI output will be presented as a hypothesis with supporting evidence and human validation—not as an autonomous operational decision.

## Contributing

Read [AGENTS.md](AGENTS.md) for the architecture constraints, engineering conventions, definition of done, and current milestone. Keep changes focused, include tests for behavior changes, and use Conventional Commit messages.
