# AGENTS.md

Instructions for AI coding agents and human contributors working in this repository.

## Project

Multi-tenant REST API for booking shared company resources (rooms, equipment, vehicles).
Its core rule is that **active bookings of a resource never overlap**. The database enforces
this rule; see `docs/adr/0002-*`.

Stack: Java 25, Spring Boot 4.2, PostgreSQL 18, Flyway, Maven Wrapper, Testcontainers.

## Commands

| Task | Command |
|---|---|
| Start local DB | `cp .env.example .env` (set `POSTGRES_PASSWORD` and `JWT_SECRET`), then `docker compose up -d` |
| Run the app | `./mvnw spring-boot:run` |
| Run with throwaway DB | `./mvnw spring-boot:test-run` (Testcontainers, no compose) |
| Format code | `./mvnw spotless:apply` |
| Unit tests (no Docker) | `./mvnw test` |
| Run in containers | `docker compose --profile app up -d --build --wait` |
| Demo data (app running) | `./scripts/seed.sh` |
| Regenerate API contract | `./mvnw verify -Dit.test=OpenApiContractIT -Dopenapi.update=true` |
| Full check (CI parity) | `./mvnw verify`: format check, unit + integration tests, coverage gate |

Always run `./mvnw verify` before proposing a commit. It needs a running Docker daemon.

## Layout

```
src/main/java/dev/portfolio/resourcebooking/
  shared/        cross-cutting: error handling, security, rate limiting, OpenAPI, web filters
  identity/      api/ application/ domain/: users, JWT + refresh tokens
  organization/  api/ application/ domain/: tenants, memberships, booking policy
  resource/      api/ application/ domain/: bookable resources (BookableResource)
  booking/       api/ application/ domain/ infrastructure/persistence/: hexagonal (ADR-0006)
  audit/         api/ application/ persistence/: append-only audit trail (ADR-0007)
src/main/resources/db/migration/   Flyway migrations V<n>__<description>.sql
docs/architecture.md               diagrams: modules, hexagon, ER model, key sequences
docs/adr/                          Architecture Decision Records
docs/openapi.json                  versioned API contract (checked by OpenApiContractIT)
docs/bruno/, docs/http/            request collections; keep in sync with API changes
scripts/seed.sh                    demo data through the public API
```

## Rules

- **Code, identifiers, commits and docs are in English.** `README.es.md` is the only Spanish file.
- **Never edit an applied migration.** Add a new `V<n+1>__*.sql` instead.
- **Never commit secrets.** Configuration comes from environment variables or `.env`, which is
  git-ignored. Only `.env.example` with empty secret values is versioned.
- Expected failures extend `shared.error.ApplicationException` (stable `code` + `ErrorCategory`);
  `GlobalExceptionHandler` is the only place that maps them to HTTP. Never return raw stack traces.
- Integration tests use the `@IntegrationTest` meta-annotation; `AuthTestSupport` and
  `OrganizationTestSupport` set up users, tokens and organizations through the real API.
- Architecture rules live in `ArchitectureTest` (ArchUnit) and must stay green.
- Never expose JPA entities from controllers. Use request and response DTOs (Java records).
- Every query on tenant data must be scoped by `organizationId`.
- Authorize tenant operations by calling `OrganizationAccess.require(...)` first in the
  application service. Non-members get `404`, insufficient roles `403` (ADR-0004).
- Modules use each other only through their `application` package (ArchUnit-enforced). For
  example, `organization` reads users through `identity.application.UserDirectory`. The only
  `organization.domain` types other modules may use are `MemberRole` and `BookingPolicy`.
- List endpoints take validated `page`/`size` (max `Paging.MAX_SIZE`), return `PageResponse` and
  have a deterministic sort. Client sorting goes through a `SortParser` whitelist; never bind
  arbitrary sort properties.
- Escape user input used in `LIKE` patterns (see `ResourceSpecifications.containsPattern`).
- Updates of shared, multi-editor data use `ETags` (`ETag` on reads, required `If-Match` on `PUT`).
- Resources are archived, never deleted.
- Every state-changing use case publishes a `shared.audit.AuditEvent` after the change succeeds,
  inside its transaction. Business modules never import `audit`. Never update or delete audit rows.
- `booking/domain` is plain Java: only the JDK and `shared.error` (ArchUnit-enforced). Use cases
  depend on the `BookingRepository` port; JPA lives in `booking/infrastructure/persistence`.
- Never replace the overlap exclusion constraint with an application-level check. Keep the
  per-resource advisory lock in the adapter; it prevents deadlocks under contention.
- Integration tests end in `*IT` and use real PostgreSQL via `TestcontainersConfiguration`.
  Unit tests end in `*Test` and must not need Docker.
- Inject `java.time.Clock` instead of calling `Instant.now()` in business logic.
- Commits follow [Conventional Commits](https://www.conventionalcommits.org/):
  `feat(booking): ...`, `fix: ...`, `chore: ...`, `docs: ...`, `test: ...`, `ci: ...`.
- Significant decisions get an ADR in `docs/adr/`.
- API changes: regenerate `docs/openapi.json` and update `docs/bruno` and `docs/http` in the same
  commit. Keep `README.md` and `README.es.md` in sync.
- Base images (Dockerfile) and CI scanner images are pinned by digest; update digest and tag together.
- `.gitleaks.toml` allowlists only `src/test/resources/application-test.yaml`. Never widen it to
  silence a real finding.
- Do not push, publish or deploy without explicit approval from the maintainer.
