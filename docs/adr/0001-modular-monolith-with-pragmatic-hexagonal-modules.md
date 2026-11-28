# ADR-0001: Modular monolith with pragmatic hexagonal modules

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

The system manages organizations, members, bookable resources and bookings. The interesting
complexity lives in the booking rules: no overlaps, booking policies, approval workflow,
cancellation windows and an audit trail. The other areas are mostly validated CRUD.

There is a single team, one deployable unit and one relational database. Nothing points to
independent scaling or independent release cycles per area.

## Decision

- Build a **single deployable Spring Boot application** organized as **feature modules**:
  `identity`, `organization`, `resource`, `booking` and `shared`.
- Inside a module, apply **hexagonal (ports & adapters) only where the business rules justify
  it**:
  - `booking` gets a framework-free domain model (no Spring/JPA annotations) and use cases that
    depend on ports. Persistence and web are adapters.
  - `organization` and `resource` use JPA entities as their model, behind services. A separate
    domain model would only duplicate fields without protecting any rule.
- Modules talk to each other through their public application services, never through
  another module's repositories or entities.
- Dependency rules are **enforced by ArchUnit tests** (added once the first modules exist), not
  only by convention.

## Consequences

- ✅ Simple to run, test and deploy. Cross-module operations can share one ACID transaction.
- ✅ Booking rules are unit-testable in milliseconds, without Spring or a database.
- ✅ Clear module boundaries make a later extraction into a service possible if ever needed.
- ⚠️ Two styles coexist (rich domain in `booking`, entity-centric elsewhere). This is
  intentional and documented here so it isn't read as inconsistency.
- ⚠️ Mapping code is needed between the booking domain model and its JPA entities.

## Alternatives considered

- **Microservices.** Rejected: distributed transactions and operational overhead with no scaling
  or organizational need.
- **Layered monolith (controller/service/repository packages).** Rejected: it groups code by
  technical role, so features get scattered and boundaries erode.
- **Full hexagonal in every module.** Rejected: duplicated models with no rule to protect
  (violates KISS and YAGNI).
