# Architecture Decision Records

Short documents that record *why* a significant decision was made. They follow the format
*Context → Decision → Consequences → Alternatives*.

| ADR | Title | Status |
|---|---|---|
| [0001](0001-modular-monolith-with-pragmatic-hexagonal-modules.md) | Modular monolith with pragmatic hexagonal modules | Accepted |
| [0002](0002-postgresql-flyway-and-no-cache.md) | PostgreSQL as the single datastore, Flyway migrations, no cache yet | Accepted |
| [0003](0003-stateless-jwt-with-rotating-refresh-tokens.md) | Stateless JWT access tokens with rotating, revocable refresh tokens | Accepted |
| [0004](0004-tenant-scoped-authorization-with-database-roles.md) | Tenant-scoped authorization with roles read from the database | Accepted |
| [0005](0005-resource-catalog-soft-delete-etags-and-safe-filtering.md) | Resource catalog with soft delete, ETag-based optimistic concurrency and safe filtering | Accepted |
| [0006](0006-booking-overlap-protection-and-lifecycle.md) | Booking overlap protection in PostgreSQL, a pure domain model and an explicit lifecycle | Accepted |
| [0007](0007-in-transaction-append-only-audit-trail.md) | Append-only audit trail written in the same transaction, through application events | Accepted |
| [0008](0008-production-hardening.md) | Production hardening: container image, HTTP security headers, CORS and supply-chain scanning | Accepted |

A new ADR gets the next number and is never rewritten once accepted. If a decision changes, a
new ADR supersedes the old one.
