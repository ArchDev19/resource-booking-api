# Resource Booking API

[![CI](https://github.com/ArchDev19/resource-booking-api/actions/workflows/ci.yml/badge.svg)](https://github.com/ArchDev19/resource-booking-api/actions/workflows/ci.yml)
[![CodeQL](https://github.com/ArchDev19/resource-booking-api/actions/workflows/codeql.yml/badge.svg)](https://github.com/ArchDev19/resource-booking-api/actions/workflows/codeql.yml)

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
Request examples in [`docs/http/`](docs/http) ([auth](docs/http/auth.http), [organizations](docs/http/organizations.http),
[resources](docs/http/resources.http), [bookings](docs/http/bookings.http)) run in IntelliJ or the VS Code REST Client.

You can also skip compose and run against a throwaway Testcontainers database:
`./mvnw spring-boot:test-run`.

### Run everything in containers

```bash
docker compose --profile app up -d --build --wait   # PostgreSQL + the API image
```

The image is multi-stage, non-root (UID 10001), pinned by digest and has a health check. Compose
runs it with a read-only filesystem and no Linux capabilities. See
[ADR-0008](docs/adr/0008-production-hardening.md).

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

## Organizations and roles

Every resource and booking belongs to an **organization** (tenant). Users get a role per
organization:

| Action | MEMBER | MANAGER | ADMIN |
|---|:-:|:-:|:-:|
| See the organization and its booking policy | ✅ | ✅ | ✅ |
| List members | | ✅ | ✅ |
| Manage members, roles and the booking policy | | | ✅ |

| Endpoint | Purpose |
|---|---|
| `POST /api/v1/organizations` | Create one; the caller becomes its first ADMIN |
| `GET /api/v1/organizations` | The caller's organizations, with their role (paginated) |
| `GET /api/v1/organizations/{id}` | Details and booking policy |
| `PUT /api/v1/organizations/{id}/booking-policy` | Max duration, notice, horizon, cancellation window |
| `GET/POST /api/v1/organizations/{id}/members` | List members / add a registered user |
| `PATCH/DELETE /api/v1/organizations/{id}/members/{userId}` | Change a role / remove (or leave) |

- Non-members get `404` for an organization: it is indistinguishable from one that doesn't exist.
  Members whose role is too low get `403`.
- Roles are checked against the database on every request, so a role change takes effect immediately.
- An organization always keeps at least one ADMIN (`422 last-admin`), also under concurrent
  requests.

See [ADR-0004](docs/adr/0004-tenant-scoped-authorization-with-database-roles.md).

## Resources

Rooms, equipment and vehicles that belong to an organization, under
`/api/v1/organizations/{id}/resources`. Members browse them; MANAGERs create, edit and archive them.

```http
GET /api/v1/organizations/{id}/resources?type=ROOM&q=orion&minCapacity=4&sort=-capacity,name&page=0&size=20
```

- **Filters:** `type`, `q` (name contains, case-insensitive, backed by a trigram index),
  `minCapacity`, `requiresApproval` and `status` (`ARCHIVED`/`ALL` for managers only).
- **Sorting:** whitelisted fields only (`name`, `capacity`, `createdAt`); anything else returns
  `400 invalid-sort`.
- **Optimistic concurrency:** responses carry an `ETag`, and `PUT` requires `If-Match`. A stale
  version returns `412`, a missing header `428`.
- **Archive instead of delete:** `DELETE` archives the resource, because bookings keep
  referring to it. Active names are unique per organization.

See [ADR-0005](docs/adr/0005-resource-catalog-soft-delete-etags-and-safe-filtering.md).

## Bookings

```http
POST /api/v1/organizations/{id}/bookings
{"resourceId": "…", "start": "2026-12-01T09:00:00+01:00", "end": "2026-12-01T10:30:00+01:00"}
```

- **No double booking, guaranteed by PostgreSQL.** An exclusion constraint on
  `(resource_id, tstzrange(start, end, '[)'))` rejects overlapping active bookings, also under
  concurrency (`409 slot-unavailable`). Back-to-back bookings (10–11, 11–12) are fine.
- **Policy:** maximum duration, minimum notice, booking horizon and cancellation window per
  organization (`422` with a specific `code`, e.g. `booking-too-long`).
- **Lifecycle:** `CONFIRMED`, or `PENDING` until a MANAGER approves when the resource requires it.
  Transitions are actions: `POST …/bookings/{id}/approve|reject|cancel`.
- **Visibility:** members see their own bookings; managers see everything.

```mermaid
stateDiagram-v2
    [*] --> CONFIRMED: request (no approval needed)
    [*] --> PENDING: request (approval needed)
    PENDING --> CONFIRMED: approve (MANAGER)
    PENDING --> REJECTED: reject (MANAGER)
    PENDING --> CANCELLED: cancel
    CONFIRMED --> CANCELLED: cancel (owner within window, or MANAGER)
```

See [ADR-0006](docs/adr/0006-booking-overlap-protection-and-lifecycle.md), including how the
concurrency test exposed (and the design fixed) deadlocks under contention.

## Availability and audit trail

```http
GET /api/v1/organizations/{id}/resources/{resourceId}/availability?from=2026-12-01T08:00:00Z&to=2026-12-01T18:00:00Z&minDuration=60
```

Any member gets the **busy** slots of a resource (with their status, but never who booked them)
and the **free** gaps, optionally only those at least `minDuration` minutes long. The window can
span up to 31 days. The query matches the exclusion constraint's GiST index.

```http
GET /api/v1/organizations/{id}/audit-events?entityType=booking&entityId={bookingId}
```

Admins get an **append-only audit trail** of every change: who did what, when, with which request
id. Entries are written in the same transaction as the change, so a failed request leaves no
entry. PostgreSQL triggers reject any `UPDATE`, `DELETE` or `TRUNCATE` of the trail. See
[ADR-0007](docs/adr/0007-in-transaction-append-only-audit-trail.md).

## Security

- Hardening headers on every response (`Content-Security-Policy`, `nosniff`, `DENY` framing,
  `no-referrer`, HSTS over HTTPS) and CORS restricted to exact origins (`CORS_ALLOWED_ORIGINS`).
- CI runs a secret scan over the whole history (gitleaks), Trivy on dependencies and on the
  image, and CodeQL.
- See [SECURITY.md](SECURITY.md) to report a vulnerability.

## Testing

```bash
./mvnw test     # unit tests, no Docker needed
./mvnw verify   # + integration tests on real PostgreSQL, format check, coverage gate (≥80%)
```

The coverage report is written to `target/site/jacoco/index.html`.

## Roadmap

- [x] Phase 1: project bootstrap, tooling, CI
- [x] Phase 2: authentication (JWT + refresh token rotation)
- [x] Phase 3: organizations, memberships, booking policy
- [x] Phase 4: resources
- [x] Phase 5: booking lifecycle with overlap protection
- [x] Phase 6: availability queries and audit trail
- [x] Phase 7: hardening, container image, security scanning
- [ ] Phase 8: full documentation

## Architecture decisions

See [`docs/adr`](docs/adr/README.md).
