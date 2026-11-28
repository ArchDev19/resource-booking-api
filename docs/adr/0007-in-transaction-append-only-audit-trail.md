# ADR-0007: Append-only audit trail written in the same transaction, through application events

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

Administrators must be able to answer "who did what, and when?" for everything that happens in
their organization: who approved this booking, who changed the cancellation policy, who
removed a member. The trail must be:

- **Complete**: no change without its entry.
- **Truthful**: no entry for a change that never committed.
- **Tamper-resistant**: entries are never modified or deleted.
- **Decoupled**: business modules should not depend on how auditing works.

## Decision

### Publish events; one listener stores them

- Use cases publish a `shared.audit.AuditEvent` (organization, actor, `action` such as
  `booking.approved`, entity type and id, small string details) through Spring's
  `ApplicationEventPublisher`.
- `audit.application.AuditRecorder` is a **synchronous `@EventListener`** with
  `@Transactional(propagation = MANDATORY)`:
  - It runs inside the publisher's transaction, so the change and its entry commit or roll back
    together (`AuditTrailIT.auditRowRollsBackWithTheChange`). A request that fails, for example
    with `409`, leaves no entry.
  - Publishing outside a transaction throws instead of recording a change that may never be
    committed.
- Business modules never import the audit module; ArchUnit enforces this. Removing or replacing
  auditing changes no business class.
- Each entry stores the request's correlation id, which links it to the corresponding log lines.

### Storage: plain JDBC, append-only enforced by PostgreSQL

- Table `audit_event` with `details jsonb`, written and read with `JdbcTemplate`. Rows are never
  updated, so an entity, dirty checking and a version column would add nothing.
  `JdbcTemplate` joins the JPA transaction on the same connection.
- `BEFORE UPDATE OR DELETE` and `BEFORE TRUNCATE` triggers raise an error. Even buggy application
  code or an ad-hoc script cannot rewrite history.
- No `ON DELETE CASCADE` from organization: deleting a tenant must not silently erase its
  history.
- Indexes serve the two access paths: newest first per organization, and the history of a single
  entity.

### Reading

`GET /api/v1/organizations/{id}/audit-events` is ADMIN-only, newest first, paginated, and
filterable by entity, actor, action and time window.

### What is recorded

| Action | When |
|---|---|
| `organization.created`, `organization.policy-changed` | Tenant created, policy replaced (new values) |
| `member.added`, `member.role-changed` (from/to), `member.removed`, `member.left` | Membership changes |
| `resource.created`, `resource.updated`, `resource.archived` | Catalog changes |
| `booking.created`, `booking.approved`, `booking.rejected`, `booking.cancelled` | Lifecycle, with the resulting status |

## Consequences

- ✅ The trail is consistent with the data by construction, not by convention.
- ✅ New auditable actions are one `publishEvent` call.
- ⚠️ An audit insert failure aborts the business operation. This is intended: an unaudited change
  is worse than a failed request.
- ⚠️ The trail grows forever. Partition by month and archive old partitions when volume requires
  it.
- ⚠️ Denied attempts (`401`/`403`) are not in the trail; they go to the logs with the request
  id. Shipping security events to a SIEM is the production answer.
- ⚠️ A database superuser can still disable the triggers. Protecting against the DBA requires
  streaming events to external write-once storage.

## Alternatives considered

- **`@TransactionalEventListener(AFTER_COMMIT)`.** It would not slow the main transaction, but an
  entry is lost if the process dies between the commit and the audit write. That violates
  "complete".
- **Transactional outbox + message broker.** The right choice when other systems consume the
  events. Here a broker would be infrastructure without a consumer. The `audit_event` table can
  later act as the outbox.
- **Hibernate Envers.** It gives automatic row versioning, but records *field diffs*, not *business
  actions*. "booking.approved by X" is more useful to an admin than "status changed from
  PENDING to CONFIRMED", and Envers would not cover the JDBC-only paths.
- **Database triggers that write the audit rows.** They are complete, but they don't know the
  actor or the request id without session-variable tricks.
