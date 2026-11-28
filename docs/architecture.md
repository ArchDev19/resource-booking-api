# Architecture

This document shows how the system is put together. The *why* behind each decision is in the
[ADRs](adr/README.md).

## 1. Context

```mermaid
flowchart LR
    client["Client<br/>(SPA, mobile app, script)"]
    api["Resource Booking API<br/>Spring Boot 4 · Java 25"]
    db[("PostgreSQL 18<br/>btree_gist · pg_trgm")]
    client -- "HTTPS · JSON<br/>Bearer JWT" --> api
    api -- "JDBC · Flyway" --> db
```

One deployable unit and one database (ADR-0001, ADR-0002). The API is stateless: any number of
instances can run behind a load balancer. The only per-instance state is the auth rate-limit
buckets (ADR-0003).

## 2. Modules

```mermaid
flowchart TB
    subgraph web["HTTP layer (api/ package of each module)"]
        direction LR
        authApi[identity.api]
        orgApi[organization.api]
        resApi[resource.api]
        bookApi[booking.api]
        auditApi[audit.api]
    end

    subgraph modules["Application services (public module APIs)"]
        direction LR
        identity["identity<br/>AuthService · UserDirectory"]
        organization["organization<br/>OrganizationAccess · OrganizationDirectory"]
        resource["resource<br/>ResourceService · ResourceDirectory"]
        booking["booking<br/>BookingService"]
        audit["audit<br/>AuditRecorder · AuditQueryService"]
    end

    shared["shared<br/>errors (RFC 9457) · security · rate limiting<br/>paging/sorting/ETags · AuditEvent · correlation id"]

    authApi --> identity
    orgApi --> organization
    resApi --> resource
    bookApi --> booking
    auditApi --> audit

    organization --> identity
    resource --> organization
    booking --> organization
    booking --> resource
    audit --> organization

    booking -. "publishes AuditEvent" .-> shared
    resource -. "publishes AuditEvent" .-> shared
    organization -. "publishes AuditEvent" .-> shared
    shared -. "@EventListener" .-> audit
```

Rules enforced by `ArchitectureTest` (ArchUnit):

- Modules use each other **only through their `application` package**. The only domain types
  they may share are the value types `MemberRole` and `BookingPolicy`.
- `shared` depends on no module.
- **No business module depends on `audit`.** They publish `shared.audit.AuditEvent`, and audit
  listens (ADR-0007).
- Controllers never use repositories; domain classes never use web or application classes.

## 3. The booking module: ports and adapters

The booking rules are the core of the system, so only this module gets a framework-free domain
(ADR-0001, ADR-0006).

```mermaid
flowchart LR
    subgraph driving["Driving adapters"]
        ctrl["BookingController<br/>AvailabilityController"]
    end
    subgraph app["booking.application"]
        svc["BookingService<br/>(use cases)"]
        port[["BookingRepository<br/>port"]]
    end
    subgraph domain["booking.domain: plain Java"]
        agg["Booking · TimeSlot<br/>BookingRules · Availability"]
    end
    subgraph driven["Driven adapters"]
        jpa["JpaBookingRepositoryAdapter<br/>BookingEntity"]
        fake["InMemoryBookingRepository<br/>(unit tests)"]
    end
    pg[("PostgreSQL<br/>ex_booking_no_overlap")]

    ctrl --> svc
    svc --> agg
    svc --> port
    jpa -. implements .-> port
    fake -. implements .-> port
    jpa --> pg
```

## 4. Data model

Derived from the Flyway migrations (`src/main/resources/db/migration`).

```mermaid
erDiagram
    user_account ||--o{ refresh_token : "has sessions"
    user_account ||--o{ membership : "belongs via"
    organization ||--o{ membership : "has"
    organization ||--o{ bookable_resource : "owns"
    organization ||--o{ booking : "scopes"
    bookable_resource ||--o{ booking : "is booked by"
    user_account ||--o{ booking : "books"
    organization ||--o{ audit_event : "records"

    user_account {
        uuid id PK
        varchar email UK "lower-case enforced"
        varchar password_hash "bcrypt"
        varchar display_name
        timestamptz created_at
        bigint version
    }
    refresh_token {
        uuid id PK
        uuid user_id FK
        uuid family_id "rotation family"
        varchar token_hash UK "SHA-256, never the token"
        timestamptz expires_at
        timestamptz revoked_at
    }
    organization {
        uuid id PK
        varchar name
        varchar slug UK "format CHECK"
        int max_booking_minutes "policy, CHECKed"
        int min_notice_minutes
        int max_advance_days
        int cancellation_notice_minutes
        bigint version
    }
    membership {
        uuid id PK
        uuid organization_id FK
        uuid user_id FK
        varchar role "ADMIN | MANAGER | MEMBER"
        bigint version
    }
    bookable_resource {
        uuid id PK
        uuid organization_id FK
        varchar name "unique per org among active"
        varchar type "ROOM | EQUIPMENT | VEHICLE | OTHER"
        int capacity
        boolean requires_approval
        timestamptz archived_at "soft delete"
        bigint version "exposed as ETag"
    }
    booking {
        uuid id PK
        uuid organization_id FK
        uuid resource_id FK "composite FK with organization_id"
        uuid booked_by FK
        timestamptz starts_at
        timestamptz ends_at
        varchar status "PENDING | CONFIRMED | REJECTED | CANCELLED"
        uuid decided_by
        uuid cancelled_by
        bigint version
    }
    audit_event {
        uuid id PK
        uuid organization_id FK
        uuid actor_id
        varchar action "e.g. booking.approved"
        varchar entity_type
        uuid entity_id
        timestamptz occurred_at
        varchar request_id
        jsonb details
    }
```

Integrity rules that live **in the database**, not only in code:

| Rule | Mechanism |
|---|---|
| No overlapping active bookings per resource | `EXCLUDE USING gist (resource_id WITH =, tstzrange(starts_at, ends_at, '[)') WITH &&) WHERE status IN ('PENDING','CONFIRMED')` |
| A booking's resource belongs to the same tenant | Composite FK `(resource_id, organization_id)` → `bookable_resource (id, organization_id)` |
| One membership per user and organization | `UNIQUE (organization_id, user_id)` |
| Active resource names unique per organization | Partial unique index on `(organization_id, lower(name)) WHERE archived_at IS NULL` |
| Emails stored normalized | `CHECK (email = lower(email))` |
| Policy and capacity bounds | `CHECK` constraints mirroring the domain |
| Audit trail is append-only | `BEFORE UPDATE/DELETE/TRUNCATE` triggers |

## 5. Key flows

### Booking a slot under contention

```mermaid
sequenceDiagram
    autonumber
    actor M as Member
    participant C as BookingController
    participant S as BookingService
    participant A as OrganizationAccess
    participant D as Booking (domain)
    participant R as JPA adapter
    participant P as PostgreSQL

    M->>C: POST /organizations/{org}/bookings
    C->>S: create(org, caller, resource, slot)
    S->>A: require(org, caller, MEMBER)
    A->>P: SELECT membership (indexed)
    S->>D: Booking.request(slot, rules, needsApproval)
    Note over D: policy: duration, notice,<br/>horizon, whole minutes
    S->>R: insert(booking)
    R->>P: pg_advisory_xact_lock(resource)
    Note over P: concurrent inserts for the same<br/>resource queue here (no deadlocks)
    R->>P: INSERT booking
    alt overlaps an active booking
        P-->>R: 23P01 ex_booking_no_overlap
        R-->>S: SlotUnavailableException
        S-->>M: 409 slot-unavailable
    else free
        S->>S: publish AuditEvent (same transaction)
        S-->>M: 201 CONFIRMED / PENDING
    end
```

### Refresh-token rotation with reuse detection

```mermaid
sequenceDiagram
    autonumber
    actor Cl as Client
    actor At as Attacker (stolen token)
    participant API
    participant DB as refresh_token

    Cl->>API: POST /auth/refresh (token T1)
    API->>DB: UPDATE … SET revoked_at WHERE id = T1 AND revoked_at IS NULL
    DB-->>API: 1 row (won)
    API-->>Cl: new access token + T2 (same family)
    At->>API: POST /auth/refresh (token T1 again)
    API->>DB: same UPDATE
    DB-->>API: 0 rows: T1 was already used
    API->>DB: revoke whole family (T2 included)
    API-->>At: 401 invalid-refresh-token
    Cl->>API: POST /auth/refresh (T2)
    API-->>Cl: 401: the user logs in again
```

## 6. Cross-cutting concerns

| Concern | Where |
|---|---|
| Error model (RFC 9457 + `code` + `requestId`) | `shared.error.GlobalExceptionHandler` |
| Correlation id (`X-Request-Id`, MDC, stored in the audit trail) | `shared.web.CorrelationIdFilter` |
| Authentication (JWT HS256) and authorization (tenant roles) | `shared.security`, `organization.application.OrganizationAccess` |
| Rate limiting on `/auth/**` | `shared.ratelimit.AuthRateLimitFilter` |
| Pagination, whitelisted sorting, ETags | `shared.web` |
| Structured logs (ECS JSON) | `logging.structured.format.console` |
| Health probes | `/actuator/health/liveness`, `/actuator/health/readiness` |
