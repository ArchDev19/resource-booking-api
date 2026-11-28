# Resource Booking API

Multi-tenant REST API for booking shared company resources (meeting rooms, equipment,
vehicles) **without double bookings**. It also enforces booking policies, approval workflows and
cancellation windows, and keeps a full audit trail.

> 🚧 Work in progress. Built incrementally; see the roadmap below. A full README (architecture
> diagrams, ER model, API examples) arrives in the documentation phase.

## Tech stack

Java 25 · Spring Boot 4.2 · Spring Security (OAuth2 Resource Server) · PostgreSQL 18 · Flyway ·
springdoc-openapi · Bucket4j · Testcontainers · ArchUnit · JaCoCo · Spotless ·
GitHub Actions

## Quick start

Requirements: JDK 25, Docker.

```bash
cp .env.example .env              # then set POSTGRES_PASSWORD and JWT_SECRET (openssl rand -base64 32)
docker compose up -d              # PostgreSQL on localhost:5432
./mvnw spring-boot:run            # API on http://localhost:8080
curl localhost:8080/actuator/health
```

API docs: <http://localhost:8080/swagger-ui.html> · contract: `/v3/api-docs`.
Request examples: [`docs/http/auth.http`](docs/http/auth.http), which runs in IntelliJ or the VS Code REST Client.

You can also skip compose and run against a throwaway Testcontainers database:
`./mvnw spring-boot:test-run`.

## Authentication

| Endpoint | Purpose |
|---|---|
| `POST /api/v1/auth/register` | Create an account (`201`, `409` if the email exists) |
| `POST /api/v1/auth/login` | Get a 15-min JWT access token and a 7-day refresh token |
| `POST /api/v1/auth/refresh` | Rotate the refresh token; reusing an old one revokes the session |
| `POST /api/v1/auth/logout` | Revoke the session (`204`, idempotent) |
| `GET  /api/v1/users/me` | Current user (needs `Authorization: Bearer <token>`) |

Errors use RFC 9457 Problem Details with a stable `code` and the `requestId`:

```json
{
  "status": 401,
  "title": "Unauthorized",
  "detail": "Refresh token is invalid, expired or revoked",
  "code": "invalid-refresh-token",
  "requestId": "092ee7f6-bc4d-4900-b1a3-82dd6f0f932e"
}
```

The design is described in [ADR-0003](docs/adr/0003-stateless-jwt-with-rotating-refresh-tokens.md).

## Testing

```bash
./mvnw test     # unit tests, no Docker needed
./mvnw verify   # + integration tests on real PostgreSQL, format check, coverage gate (≥80%)
```

The coverage report is written to `target/site/jacoco/index.html`.

## Roadmap

- [x] Phase 1: project bootstrap, tooling, CI
- [x] Phase 2: authentication (JWT + refresh token rotation)
- [ ] Phase 3: organizations, memberships, booking policy
- [ ] Phase 4: resources
- [ ] Phase 5: booking lifecycle with overlap protection
- [ ] Phase 6: availability queries and audit trail
- [ ] Phase 7: hardening, container image, security scanning
- [ ] Phase 8: full documentation

## Architecture decisions

See [`docs/adr`](docs/adr/README.md).
