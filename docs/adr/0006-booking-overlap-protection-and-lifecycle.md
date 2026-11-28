# ADR-0006: Booking overlap protection in PostgreSQL, a pure domain model and an explicit lifecycle

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

The core promise of the system is that **two active bookings of the same resource never
overlap**, even when many people try to book the same slot at the same moment. Bookings also
follow a lifecycle (approval, rejection, cancellation) and the organization's booking policy.

A check like "SELECT overlapping bookings, then INSERT if there are none" is a race. Under
`READ COMMITTED`, two transactions can both see no conflict and both insert.

## Decision

### 1. The database guarantees "no overlap": exclusion constraint

```sql
CONSTRAINT ex_booking_no_overlap EXCLUDE USING gist (
    resource_id WITH =,
    tstzrange(starts_at, ends_at, '[)') WITH &&
) WHERE (status IN ('PENDING', 'CONFIRMED'))
```

- It is atomic and holds for concurrent transactions, manual SQL and future code paths.
- **Half-open ranges `[)`**: 10:00–11:00 and 11:00–12:00 are adjacent, not overlapping. The
  domain `TimeSlot` uses the same semantics, and slots must be whole minutes.
- **Partial**: only PENDING and CONFIRMED hold a slot. A cancelled or rejected booking frees it
  immediately.
- The adapter translates the violation (SQLSTATE `23P01`) into `409 slot-unavailable`.
- A composite foreign key `(resource_id, organization_id)` makes it impossible for a booking to
  reference another tenant's resource, even with hand-written SQL (`BookingSchemaIT`).

### 2. A per-resource advisory lock to avoid deadlocks

`BookingConcurrencyIT` (12 threads, overlapping slots) found that the constraint alone was
**correct but produced `deadlock detected` errors**. With three or more conflicting inserts in
flight, each transaction waits on the others' uncommitted rows. PostgreSQL breaks the cycle by
aborting some of them after `deadlock_timeout` (1 s). Clients would then get a 500 after a delay
instead of a 409.

Before inserting, the adapter takes `pg_advisory_xact_lock(5001, hashtext(resource_id))`.
Inserts for the **same resource** queue up, and each loser gets a clean 409. Other resources are
not affected. The lock is released at commit or rollback. The constraint remains the guarantee;
the lock only shapes the contention.

### 3. Pure domain model with ports and adapters

- `booking.domain` (`Booking`, `TimeSlot`, `BookingRules`, `BookingStatus`) is plain Java.
  ArchUnit enforces that it depends only on the JDK and the shared error base class.
  Lifecycle and policy rules are tested in milliseconds (`BookingTest`).
- `booking.application` depends on the `BookingRepository` **port**. `BookingServiceTest`
  runs the use cases against an in-memory fake.
- `booking.infrastructure.persistence` holds the JPA entity and the adapter. The `Snapshot`
  record is the only mapping surface, so a new field cannot be forgotten silently.
- Other modules are used through their application APIs (`OrganizationAccess`,
  `OrganizationDirectory`, `ResourceDirectory`), not through ports. Adding ports for them would
  only add indirection, with no rule to protect.

### 4. Lifecycle

```
request ──► CONFIRMED ──cancel──► CANCELLED
   └──────► PENDING ──approve──► CONFIRMED
               ├──reject──► REJECTED
               └──cancel──► CANCELLED
```

| Rule | Who |
|---|---|
| Approval is needed if the resource requires it and the requester is not a MANAGER | — |
| Approve, reject | MANAGER, while PENDING and before the start |
| Cancel a CONFIRMED booking | Owner, at least `cancellationNotice` before the start; MANAGER until the end |
| Withdraw a PENDING request | Owner, any time before the start |

- **PENDING holds the slot**, so two people cannot request the same slot and leave the manager
  to pick one.
- Transitions are **action endpoints** (`POST …/approve`, `/reject`, `/cancel`), not `PATCH
  {status}`. Each action has its own permission, rules, documentation and (in phase 6) audit
  entry, and clients cannot attempt arbitrary transitions.
- Concurrent transitions on one booking are resolved by `@Version` (`409`). A deterministic
  test forces the stale-write interleaving.

### 5. Visibility

MEMBERs see and cancel only their own bookings; others' bookings are `404`, like ids from other
tenants. MANAGERs see every booking in the organization. When a member searches with
`bookedBy=<someone else>`, the search is silently restricted to the member's own bookings.

## Consequences

- ✅ Double booking is impossible at the storage level, and proven under concurrency.
- ✅ Business rules are fast, framework-free unit tests.
- ⚠️ Bookings for one resource are serialized for the few milliseconds of an insert.
  Different resources are not.
- ⚠️ A PENDING request that is never decided keeps holding the slot until its start time. A
  scheduled expiry of stale requests is a possible improvement.
- ⚠️ The overlap rule depends on PostgreSQL (`btree_gist`, range types). This is accepted;
  PostgreSQL is the chosen datastore (ADR-0002).

## Alternatives considered

- **Check-then-insert in Java.** Racy under `READ COMMITTED`.
- **`SERIALIZABLE` isolation.** Correct, but every caller must retry on serialization failures,
  and false positives occur under load.
- **`SELECT … FOR UPDATE` on the resource row.** It works, but it couples bookings to the resource
  table and blocks unrelated resource edits. An advisory lock keyed by resource has the same
  effect without touching another module's table.
- **Discrete time slots (one row per 15 minutes) with a unique index.** Simple uniqueness,
  but rigid granularity and many rows per booking.
