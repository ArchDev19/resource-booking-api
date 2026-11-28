# Resource Booking API

[![CI](https://github.com/ArchDev19/resource-booking-api/actions/workflows/ci.yml/badge.svg)](https://github.com/ArchDev19/resource-booking-api/actions/workflows/ci.yml)
[![CodeQL](https://github.com/ArchDev19/resource-booking-api/actions/workflows/codeql.yml/badge.svg)](https://github.com/ArchDev19/resource-booking-api/actions/workflows/codeql.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

> 🇪🇸 [Leer en español](README.es.md)

A multi-tenant REST API for booking shared company resources (meeting rooms, equipment,
vehicles) **without double bookings, even under concurrent load**. It also enforces booking
policies, approval workflows and cancellation windows, and keeps an append-only audit trail.

It is built as a production-grade backend reference: a modular monolith with a hexagonal core,
invariants enforced by PostgreSQL, real concurrency tests, and a security-scanned container image.
Every significant decision is recorded in an [ADR](docs/adr/README.md).

## Highlights

- **No double booking, guaranteed by the database.** A PostgreSQL exclusion constraint over
  `tstzrange` rejects overlapping active bookings atomically. A 12-thread test proves exactly one
  booking wins. That test also found a deadlock under contention, fixed with a per-resource
  advisory lock ([ADR-0006](docs/adr/0006-booking-overlap-protection-and-lifecycle.md)).
- **Multi-tenant authorization.** Roles (`ADMIN`, `MANAGER`, `MEMBER`) are per organization and
  read from the database on every request, so revocation takes effect immediately.
  Non-members get `404`, never a hint ([ADR-0004](docs/adr/0004-tenant-scoped-authorization-with-database-roles.md)).
- **Secure authentication.** Short-lived JWTs plus rotating refresh tokens with reuse detection,
  bcrypt with the NIST policy, timing-safe login and per-IP rate limiting
  ([ADR-0003](docs/adr/0003-stateless-jwt-with-rotating-refresh-tokens.md)).
- **Correct under concurrency.** Write skew on "last admin" is prevented by a row lock; lost
  updates by `ETag`/`If-Match` (`412`); token races by an atomic compare-and-set. Each has a test
  that fails without the fix.
- **Append-only audit trail**, written in the same transaction as the change and protected by
  database triggers ([ADR-0007](docs/adr/0007-in-transaction-append-only-audit-trail.md)).
- **Hardened delivery.** Non-root, read-only, digest-pinned image; security headers; gitleaks,
  Trivy and CodeQL in CI ([ADR-0008](docs/adr/0008-production-hardening.md)).

## Architecture

```mermaid
flowchart LR
    client[Client] -- "HTTPS · JWT" --> api
    subgraph api["Spring Boot modular monolith"]
        direction TB
        identity[identity] --- organization[organization]
        organization --- resource[resource]
        resource --- booking["booking<br/>(hexagonal, pure domain)"]
        audit[audit]
    end
    api --> db[("PostgreSQL<br/>exclusion constraint · triggers")]
```

Modules talk only through their public application services, and ArchUnit enforces it. The
booking domain is plain Java behind a persistence port. Diagrams for modules, the hexagon, the ER
model and the key sequences are in [docs/architecture.md](docs/architecture.md).

## Tech stack

| Area | Choice | Why |
|---|---|---|
| Language / framework | Java 25, Spring Boot 4.2 | LTS Java; mature ecosystem for security, data and observability |
| Database | PostgreSQL 18, Flyway | Range types + exclusion constraints solve the core problem in the database ([ADR-0002](docs/adr/0002-postgresql-flyway-and-no-cache.md)) |
| Security | Spring Security (OAuth2 Resource Server), Bucket4j | Standard JWT validation; token-bucket rate limiting |
| API docs | springdoc-openapi | Contract generated from code, versioned in [`docs/openapi.json`](docs/openapi.json) |
| Testing | JUnit 5, Testcontainers, ArchUnit, JaCoCo | Integration tests on real PostgreSQL; executable architecture rules |
| Quality | Spotless (google-java-format), CodeQL | No style debates; static security analysis |
| Delivery | Docker (multi-stage), GitHub Actions, Trivy, gitleaks | Reproducible image; scanning blocks the merge |

## Quick start

Requirements: **JDK 25** and **Docker**.

```bash
cp .env.example .env                 # set POSTGRES_PASSWORD and JWT_SECRET (openssl rand -base64 32)
docker compose up -d                 # PostgreSQL on localhost:5432
./mvnw spring-boot:run               # API on http://localhost:8080
./scripts/seed.sh                    # demo organization, users, resources and bookings
```

Or run everything in containers: `docker compose --profile app up -d --build --wait`.

- Swagger UI: <http://localhost:8080/swagger-ui.html> · OpenAPI: `/v3/api-docs`
- Demo users (password `demo-password-123`, local only): `ana.admin@demo.test`,
  `bruno.manager@demo.test`, `carla.member@demo.test`
- Request collections: [Bruno](docs/bruno) (with assertions) and [`.http` files](docs/http)
  for IntelliJ and VS Code

## API overview

All endpoints are under `/api/v1` and, except auth, require `Authorization: Bearer <token>`.

| Area | Endpoints |
|---|---|
| Auth | `POST /auth/register` · `/auth/login` · `/auth/refresh` · `/auth/logout` · `GET /users/me` |
| Organizations | `POST /organizations` · `GET /organizations` · `GET /organizations/{id}` · `PUT /organizations/{id}/booking-policy` |
| Members | `GET, POST /organizations/{id}/members` · `PATCH, DELETE /organizations/{id}/members/{userId}` |
| Resources | `GET, POST /organizations/{id}/resources` · `GET, PUT, DELETE /organizations/{id}/resources/{rid}` |
| Availability | `GET /organizations/{id}/resources/{rid}/availability?from&to&minDuration` |
| Bookings | `GET, POST /organizations/{id}/bookings` · `GET …/bookings/{bid}` · `POST …/{bid}/approve` · `/reject` · `/cancel` |
| Audit | `GET /organizations/{id}/audit-events?entityType&entityId&actorId&action&from&to` |

### Example: book a room

```http
POST /api/v1/organizations/{orgId}/bookings
Authorization: Bearer eyJhbGciOiJIUzI1NiJ9…
Content-Type: application/json

{"resourceId": "…", "start": "2026-12-01T09:00:00+01:00", "end": "2026-12-01T10:30:00+01:00"}
```

```http
HTTP/1.1 201 Created
Location: /api/v1/organizations/{orgId}/bookings/{bookingId}

{"id": "…", "status": "CONFIRMED", "start": "2026-12-01T08:00:00Z", "end": "2026-12-01T09:30:00Z", …}
```

### Errors

Every error is [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) Problem Details with a stable,
machine-readable `code` and the `requestId` that appears in the logs and the audit trail:

```json
{
  "status": 409,
  "title": "Conflict",
  "detail": "The resource is already booked for an overlapping time",
  "code": "slot-unavailable",
  "requestId": "6d0fe948-10f8-4d12-be32-c5c4d390f7fe"
}
```

| Status | Meaning | Example codes |
|---|---|---|
| 400 | Invalid input | `validation-failed`, `invalid-sort`, `invalid-slug` |
| 401 | Missing or invalid credentials | `unauthenticated`, `invalid-credentials`, `invalid-refresh-token` |
| 403 | Member, but role too low | `insufficient-role` |
| 404 | Not found, **or not yours to see** | `organization-not-found`, `booking-not-found` |
| 409 | Conflicts with current state | `slot-unavailable`, `resource-name-taken`, `concurrent-modification` |
| 412 / 428 | Stale or missing `If-Match` | `precondition-failed`, `precondition-required` |
| 422 | Business rule | `booking-too-long`, `cancellation-window-closed`, `last-admin` |
| 429 | Rate limited (`Retry-After`) | `rate-limit-exceeded` |

### Booking lifecycle

```mermaid
stateDiagram-v2
    [*] --> CONFIRMED: request (no approval needed)
    [*] --> PENDING: request (approval needed)
    PENDING --> CONFIRMED: approve (MANAGER)
    PENDING --> REJECTED: reject (MANAGER)
    PENDING --> CANCELLED: cancel
    CONFIRMED --> CANCELLED: cancel (owner within window, or MANAGER)
```

## Testing

```bash
./mvnw test     # unit tests only; no Docker needed, runs in seconds
./mvnw verify   # + integration tests on real PostgreSQL, format check, coverage gate
```

At the time of writing: **200 unit tests** and **160 integration tests**, 97.7 % line and 91.8 %
branch coverage. The build fails below 80 % line coverage.

| Layer | What it covers | Example |
|---|---|---|
| Domain unit tests | Booking rules and lifecycle, time slots, free-slot computation | `BookingTest`, `AvailabilityTest` |
| Use-case tests | Authorization and orchestration against an in-memory port | `BookingServiceTest` |
| HTTP integration | Every endpoint over MockMvc with real tokens and PostgreSQL | `BookingApiIT`, `MembershipApiIT` |
| Concurrency | Same slot booked by 12 threads; last-admin write skew; token reuse; stale writes | `BookingConcurrencyIT`, `LastAdminConcurrencyIT` |
| Database rules | Constraints and triggers exercised with raw SQL, bypassing the app | `BookingSchemaIT`, `DatabaseMigrationIT` |
| Architecture | Module boundaries, framework-free domain | `ArchitectureTest` (11 rules) |
| Contract | `docs/openapi.json` must match the code | `OpenApiContractIT` |

The concurrency tests were checked by **removing the fix and watching them fail**. Without the
organization lock, for example, the last-admin test fails 10 out of 10 runs.

## CI/CD

Every push and pull request runs:

1. **Build, lint and test**: Spotless, unit and integration tests, coverage gate, Trivy on
   dependencies.
2. **Secret scan**: gitleaks over the full git history.
3. **Container image**: build, Trivy image scan, and a `docker compose` smoke test that must reach
   a healthy state as UID 10001.
4. **CodeQL** (`security-and-quality`), also weekly.

Dependabot keeps Maven, GitHub Actions, Docker and Compose dependencies current.

## Project structure

```
src/main/java/dev/portfolio/resourcebooking/
  shared/        errors, security, rate limiting, paging/sorting/ETags, audit event, request id
  identity/      users, JWT access tokens, refresh token rotation
  organization/  tenants, memberships and roles, booking policy
  resource/      bookable resources: filtering, ETags, archive
  booking/       domain/ application/ infrastructure/ api/: the hexagonal core
  audit/         append-only audit trail
src/main/resources/db/migration/   Flyway migrations V1–V7
docs/            architecture.md · adr/ · openapi.json · bruno/ · http/
scripts/seed.sh  demo data through the public API
```

## Design decisions

| ADR | Decision |
|---|---|
| [0001](docs/adr/0001-modular-monolith-with-pragmatic-hexagonal-modules.md) | Modular monolith; hexagonal only where rules justify it |
| [0002](docs/adr/0002-postgresql-flyway-and-no-cache.md) | PostgreSQL as the single datastore, Flyway, no cache yet |
| [0003](docs/adr/0003-stateless-jwt-with-rotating-refresh-tokens.md) | Stateless JWT + rotating refresh tokens with reuse detection |
| [0004](docs/adr/0004-tenant-scoped-authorization-with-database-roles.md) | Tenant-scoped roles from the database; 404 for outsiders |
| [0005](docs/adr/0005-resource-catalog-soft-delete-etags-and-safe-filtering.md) | Soft delete, ETag concurrency, whitelisted sorting |
| [0006](docs/adr/0006-booking-overlap-protection-and-lifecycle.md) | Exclusion constraint, advisory lock, pure domain, action endpoints |
| [0007](docs/adr/0007-in-transaction-append-only-audit-trail.md) | Audit trail through events, same transaction, append-only |
| [0008](docs/adr/0008-production-hardening.md) | Container image, security headers, CORS, supply-chain scanning |

## Known limitations and next steps

These are deliberate scope cuts, each discussed in its ADR:

- Rate-limit buckets are in memory (per instance). Move them to Redis when running several instances.
- Offset pagination. Switch to keyset pagination if catalogs grow very large.
- No email delivery, so members are added by the email of an existing account (no invitations).
- PENDING requests hold their slot until decided. A scheduled expiry could release stale ones.
- No image signing or SBOM yet. Add `cosign` and an SBOM attestation once there is a registry.
- PostgreSQL Row-Level Security as a second tenant-isolation layer.

## Contributing and license

See [CONTRIBUTING.md](CONTRIBUTING.md) and [SECURITY.md](SECURITY.md). Licensed under the
[MIT License](LICENSE).
