# ADR-0005: Resource catalog with soft delete, ETag-based optimistic concurrency and safe filtering

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

Each organization manages a catalog of bookable resources (rooms, equipment, vehicles). The
catalog:

- Is edited by several managers, sometimes at the same time.
- Is referenced by bookings (phase 5), including past ones that must stay readable.
- Is browsed with filters, text search and sorting, by every member.

## Decision

### Archive instead of delete

`DELETE /resources/{id}` sets `archived_at`; nothing is physically removed.

- Bookings keep a valid foreign key and the history stays meaningful.
- Archived resources are hidden by default. `status=ARCHIVED|ALL` is available to MANAGERs only.
- Archiving is idempotent (`204` every time), and an archived resource cannot be edited
  (`422 resource-archived`) or booked.
- Names are unique per organization, case-insensitively, **among active resources only**: a
  partial unique index on `(organization_id, lower(name)) WHERE archived_at IS NULL`. A
  retired "Room A" doesn't block a new one. The service pre-check gives a clear error, and the
  index settles races (`ResourceApiIT` fires 6 concurrent creations: exactly one `201`).
  Only that constraint is translated to `409`; other integrity errors are not hidden.

### Optimistic concurrency over HTTP: `ETag` / `If-Match`

The entity `@Version` is exposed as a strong `ETag` (`"3"`).

| Situation | Response |
|---|---|
| `PUT` with the current `If-Match` | `200`, new `ETag` |
| `PUT` with an old `If-Match` (someone changed it meanwhile) | `412 precondition-failed` |
| `PUT` without `If-Match` | `428 precondition-required` (RFC 6585) |
| `If-Match: *` | Unconditional, as RFC 9110 defines |
| `GET` with a matching `If-None-Match` | `304` (free with Spring's `ResponseEntity.eTag`) |

`If-Match` is **required**, so every client is forced to handle lost updates instead of
overwriting a change it never saw. The `@Version` column still guards the small window between
the comparison and the commit (`409`).

### Filtering and sorting

- Filters (`type`, `q`, `minCapacity`, `requiresApproval`, `status`) are composed with JPA
  Criteria (`Specification`). Every value is a bound parameter, and the
  `organization_id = ?` predicate is always present.
- **`LIKE` wildcards are escaped.** Without escaping, a search for `%` matches every row and `_`
  matches any character; it can also be used to make queries expensive.
- **Sort fields are whitelisted** (`name`, `capacity`, `createdAt`; `-` prefix for descending).
  Public names are mapped to entity properties, and unknown fields return
  `400 invalid-sort`. A unique tie-breaker (`id`) is always appended, so pages are deterministic.
- **Text search uses a trigram GIN index** (`pg_trgm`) on `lower(name)`, because a B-tree cannot
  serve `LIKE '%term%'`. `DatabaseMigrationIT` checks that the planner can use it.

## Consequences

- ✅ No lost updates, no orphaned bookings, no tenant leaks through ids or filters.
- ✅ Clients can cache single resources with conditional `GET`.
- ⚠️ Clients must send `If-Match`. That is slightly more work, and it is documented in OpenAPI and
  in `docs/http/resources.http`.
- ⚠️ Archived rows stay forever. Fine at this scale; partition or purge old ones if it ever
  matters.
- ⚠️ Offset pagination slows down on very deep pages. Keyset (cursor) pagination is the upgrade
  path if catalogs grow into the tens of thousands.

## Alternatives considered

- **Hard delete with `ON DELETE RESTRICT`.** It blocks deleting any resource that was ever
  booked, which is confusing for users.
- **Hibernate `@SoftDelete` / `@SQLRestriction`.** It hides archived rows globally, but managers
  need to see them, and implicit filters surprise readers of the code. Explicit status
  filtering is clearer.
- **`PATCH` with JSON Merge Patch.** More flexible, but a full `PUT` of six fields is simpler and
  keeps one validation path.
- **Spring's `Pageable` sort binding.** It accepts any property name from the client, which is
  exactly what the whitelist prevents.
