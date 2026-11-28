# ADR-0004: Tenant-scoped authorization with roles read from the database

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

Every resource and booking belongs to one **organization** (tenant). A user can belong to several
organizations, with a different role in each one. We need to:

- Prevent any access across tenants (OWASP API1: Broken Object Level Authorization).
- Let roles change, or memberships be removed, with immediate effect.
- Keep the check in one place that the resource and booking modules can reuse.
- Guarantee that an organization never ends up without an administrator.

## Decision

### Roles

Three hierarchical roles per membership. Each role includes the permissions of the ones below:

| Action | MEMBER | MANAGER | ADMIN |
|---|:-:|:-:|:-:|
| See the organization and its booking policy | ✅ | ✅ | ✅ |
| Leave the organization | ✅ | ✅ | ✅ ¹ |
| List members | | ✅ | ✅ |
| Add/remove members, change roles, change the booking policy | | | ✅ |

¹ Unless they are the last ADMIN.

### One authorization component, checked against the database

`OrganizationAccess.require(organizationId, userId, requiredRole)` runs a single indexed query on
`membership (organization_id, user_id)`.

- The JWT carries only the user id (ADR-0003). Roles are never read from the token, so a removed
  or demoted member loses access on their **next request**. This is covered by
  `MembershipApiIT`.
- Application services call it explicitly as their first statement. We considered
  `@PreAuthorize("@access.has(#orgId, 'ADMIN')")`, but SpEL strings are not type-checked,
  are easy to forget on one method, and the check is less visible in code reviews and unit
  tests.

### 404 for outsiders, 403 for insufficient role

- **Not a member → `404 organization-not-found`.** The response is identical to the one for an id
  that doesn't exist, so outsiders cannot probe which organization ids exist.
- **Member with a role that is too low → `403 insufficient-role`.** The caller already knows the
  organization exists, so being explicit helps them and leaks nothing.

### Tenant isolation in queries

Every repository method on tenant data takes `organizationId` (AGENTS.md rule). There is no
"list all organizations" endpoint. `GET /organizations` returns only the caller's own memberships.

### Invariant: at least one ADMIN

Checking "is there another admin?" and then writing is a read-then-write, so it is subject to
**write skew** under PostgreSQL's default `READ COMMITTED`. Two admins leaving at the same time
would each see the other, both succeed, and the organization would be left without an admin.

Every operation that can remove an admin first takes `SELECT … FOR UPDATE` on the
organization row. That serializes membership changes **per organization**, and every read after
the lock sees the previous holder's committed state. `LastAdminConcurrencyIT` races two admins
leaving, and two admins demoting each other. Exactly one request wins, and one admin always
remains. With the lock removed, the same test fails on every run, ending with zero admins.

### Concurrent policy edits

`organization.version` (`@Version`) detects lost updates; the loser gets
`409 concurrent-modification`.

## Consequences

- ✅ A single, testable check that other modules reuse; tenant leaks need a missing call, which
  integration tests cover per endpoint.
- ✅ Role changes and removals take effect immediately.
- ⚠️ One extra indexed query per request on tenant data. If it ever matters, cache memberships
  briefly (and accept that revocation is delayed), or include them in the token.
- ⚠️ Membership changes within one organization are serialized. They are rare, and the lock is
  held for milliseconds, so this is acceptable.
- ⚠️ Members are added by email to an existing account; there is no invitation flow (it requires
  email delivery). An ADMIN can therefore learn whether an email has an account. The endpoint is
  restricted to admins and authenticated.

## Alternatives considered

- **Roles in the JWT.** No per-request query, but revocation would wait up to the token's lifetime,
  and a token would have to list every organization of the user.
- **PostgreSQL Row-Level Security.** Strong isolation in the database itself, but it needs the
  tenant id set on each connection (`SET app.tenant_id`), which is easy to get wrong with
  connection pools. It is a good second layer for a future iteration.
- **`SERIALIZABLE` isolation for membership changes.** It also prevents write skew, but requires
  retry handling for serialization failures. A targeted row lock is simpler and deterministic.
