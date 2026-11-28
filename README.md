# Resource Booking API

Multi-tenant REST API for booking shared company resources (meeting rooms, equipment,
vehicles) **without double bookings**. It also enforces booking policies, approval workflows and
cancellation windows, and keeps a full audit trail.

> 🚧 Work in progress. Built incrementally; see the roadmap below. A full README (architecture
> diagrams, ER model, API examples) arrives in the documentation phase.

## Tech stack

Java 25 · Spring Boot 4.2 · PostgreSQL 18 · Flyway · Testcontainers · JaCoCo · Spotless ·
GitHub Actions

## Quick start

Requirements: JDK 25, Docker.

```bash
cp .env.example .env              # then set POSTGRES_PASSWORD
docker compose up -d              # PostgreSQL on localhost:5432
./mvnw spring-boot:run            # API on http://localhost:8080
curl localhost:8080/actuator/health
```

You can also skip compose and run against a throwaway Testcontainers database:
`./mvnw spring-boot:test-run`.

## Testing

```bash
./mvnw test     # unit tests, no Docker needed
./mvnw verify   # + integration tests on real PostgreSQL, format check, coverage gate (≥80%)
```

The coverage report is written to `target/site/jacoco/index.html`.

## Roadmap

- [x] Phase 1: project bootstrap, tooling, CI
- [ ] Phase 2: authentication (JWT + refresh token rotation)
- [ ] Phase 3: organizations, memberships, booking policy
- [ ] Phase 4: resources
- [ ] Phase 5: booking lifecycle with overlap protection
- [ ] Phase 6: availability queries and audit trail
- [ ] Phase 7: hardening, container image, security scanning
- [ ] Phase 8: full documentation

## Architecture decisions

See [`docs/adr`](docs/adr/README.md).
