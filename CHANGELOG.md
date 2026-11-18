# Changelog

All notable changes to OpsPilot will be documented in this file.

The project uses Semantic Versioning. While the major version is zero, minor releases may still contain breaking API changes; those changes must be called out explicitly here.

## [Unreleased]

### Added

- bounded incident pagination and filtering;
- incident lifecycle transitions with required resolution summaries;
- chronological incident audit events;
- liveness and readiness probes with graceful shutdown;
- request correlation identifiers;
- non-root container packaging and local Compose configuration;
- automated backend and container verification; and
- a repeatable k6 incident-lifecycle scenario.

### Changed

- the incident collection response now uses a page envelope instead of a bare JSON array;
- project documentation now distinguishes implemented features from the planned architecture.

## Release process

1. Move unreleased entries under a dated version heading.
2. Remove `-SNAPSHOT` from the Maven project version.
3. Run `./mvnw verify` and build the container.
4. Merge the release commit and create an annotated `vMAJOR.MINOR.PATCH` tag.
5. Publish release notes from this changelog.
6. Advance the Maven version to the next development snapshot.
