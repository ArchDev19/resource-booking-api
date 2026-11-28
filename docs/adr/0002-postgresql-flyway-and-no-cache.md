# ADR-0002: PostgreSQL as the single datastore, Flyway migrations, no cache yet

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

The data is strongly relational (organization → resources → bookings → history) and has
invariants that must hold **under concurrency**. The most important one: two active bookings
for the same resource must never overlap in time.

An application-level check ("SELECT overlapping, then INSERT") has a race window. Two
concurrent transactions can both see "no overlap" and both insert.

## Decision

1. **PostgreSQL** is the only datastore.
   - The no-overlap invariant is enforced by an **exclusion constraint**:
     `EXCLUDE USING gist (resource_id WITH =, tstzrange(start_at, end_at, '[)') WITH &&) WHERE (status IN ('PENDING','CONFIRMED'))`.
     It needs the `btree_gist` extension, which migration `V1` enables.
   - The application still pre-checks overlaps so it can return a precise error. The constraint
     is the final guarantee: a violation (SQLState `23P01`) is translated into `409 Conflict`.
   - All timestamps are stored as `timestamptz` and handled in UTC.
2. **Flyway** owns the schema through versioned SQL migrations. Hibernate runs with
   `ddl-auto=validate` and never changes the schema.
3. **No cache and no NoSQL store** for now:
   - Availability data changes with every booking, so a cache would add invalidation bugs on
     the most critical read.
   - Expected load is served by indexed PostgreSQL queries.
   - We revisit this only with measured evidence (latency/throughput). Redis would then also
     back distributed rate limiting.

## Consequences

- ✅ The core invariant is guaranteed atomically by the database, whatever happens in
  application code or across instances.
- ✅ Schema history is reviewable in Git and reproducible in every environment and test.
- ⚠️ Couples us to PostgreSQL (`btree_gist`, `tstzrange`). This is acceptable and deliberate.
  Tests therefore run against **real PostgreSQL via Testcontainers**, never H2.

## Alternatives considered

- **Pessimistic lock (`SELECT ... FOR UPDATE`) on the resource row.** It works, but it serializes
  all bookings of a resource, and every write path has to remember to take the lock.
- **SERIALIZABLE isolation.** Correct, but it pushes retry logic into every write path.
- **MongoDB.** There is no multi-document constraint that expresses range exclusion. It would
  require locks in application code.
