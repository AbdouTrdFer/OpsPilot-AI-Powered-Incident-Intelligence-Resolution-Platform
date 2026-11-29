# ADR-0001: Build the MVP as a Modular Monolith

- Status: Accepted
- Date: 2026-08-17

## Context

The target OpsPilot architecture contains multiple Spring Boot services, an API
gateway, AI/ML services, RAG, observability and OCI infrastructure.

Implementing everything simultaneously would increase complexity and could prevent
the delivery of a working product.

## Decision

The first version will contain:

- React and TypeScript dashboard
- One Spring Boot backend organized into clear modules:
  - identity and access
  - service catalog
  - incidents
  - runbooks
  - incident analysis
- Oracle Database for relational data
- Docker Compose for the local environment
- OpenAPI documentation
- Unit and integration tests
- GitHub Actions for continuous integration

The Python AI service, Vector Search, RAG, observability and OCI deployment will be
introduced incrementally.

Microservices will be extracted only when a module has a clear independent
deployment or scaling requirement.

## First Vertical Slice

1. Register a monitored service
2. Create an incident
3. Update its severity and status
4. Move it through `OPEN → INVESTIGATING → RESOLVED`
5. Display incidents on the dashboard

## Consequences

This approach keeps the MVP achievable while preserving the final architecture
vision of OpsPilot.