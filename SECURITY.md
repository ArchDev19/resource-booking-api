# Security policy

## Reporting a vulnerability

Please **do not open a public issue**. Use GitHub's
[private vulnerability reporting](https://github.com/ArchDev19/resource-booking-api/security/advisories/new)
instead, with steps to reproduce and the affected version or commit.

You can expect an acknowledgement within a few days. This is a portfolio project maintained on a
best-effort basis.

## What is in place

See [ADR-0008](docs/adr/0008-production-hardening.md) for the full list. In short:

- Authentication: short-lived JWTs and rotating refresh tokens with reuse detection (ADR-0003).
- Authorization: roles per organization, checked against the database on every request; no
  cross-tenant access (ADR-0004).
- CI: secret scanning over the full history, dependency and image vulnerability scanning, and
  CodeQL.
- Container: non-root, read-only filesystem, no Linux capabilities.
