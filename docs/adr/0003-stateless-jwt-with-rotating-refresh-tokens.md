# ADR-0003: Stateless JWT access tokens with rotating, revocable refresh tokens

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

Clients (a SPA, mobile apps, scripts) authenticate with email and password. We want:

- No server-side session lookup on every request (the API scales horizontally).
- The ability to end a session (logout, stolen device). Plain JWTs cannot be revoked.
- Limited damage if a token leaks.
- Protection of the login endpoint against brute force.

## Decision

### Two tokens

| | Access token | Refresh token |
|---|---|---|
| Format | JWT (HS256), signed by this API | Opaque: 256 random bits, base64url |
| Lifetime | 15 min (`JWT_ACCESS_TOKEN_TTL`) | 7 days (`JWT_REFRESH_TOKEN_TTL`) |
| Storage on server | None (stateless) | SHA-256 hash in `refresh_token` |
| Revocable | No: short lifetime bounds exposure | Yes |
| Claims | `iss`, `sub` (user id), `iat`, `exp` | none |

- **No roles and no PII in the JWT.** Permissions are granted per organization (phase 3) and
  checked against the database on each request. A removed membership therefore takes effect
  immediately, not after the token expires.

### Rotation with reuse detection (RFC 9700 §4.14)

- Every `/auth/refresh` consumes the presented token and returns a new one in the same
  **family**.
- Consumption is an atomic `UPDATE … WHERE id = ? AND revoked_at IS NULL`. Under concurrency only
  one request wins (covered by `RefreshTokenConcurrencyIT`).
- Presenting an already-consumed token means someone holds a copy. The whole family is revoked,
  which logs out both the attacker and the victim. That transaction uses `noRollbackFor`, so the
  revocation survives the error.

### Algorithm: HS256

The API is the only issuer and the only verifier, so a shared secret is sufficient and simpler
to operate. The decoder pins HS256, which rules out `alg=none` and algorithm-confusion attacks.
The key is ≥ 256 bits, comes from `JWT_SECRET` and is validated at startup.

**Move to RS256/ES256 + JWKS** when another service has to verify tokens: that service should
not receive a key that can also mint them.

### Passwords

- bcrypt through `DelegatingPasswordEncoder` (`{bcrypt}` prefix allows a future algorithm change).
- NIST 800-63B policy: 12–64 characters, ≤ 72 UTF-8 bytes (bcrypt's limit), no composition rules.
- "Unknown email" and "wrong password" return the same error and take the same time (a dummy hash
  is compared), which prevents account enumeration.
- Exception: `register` answers `409` for an existing email. This is a conscious usability
  trade-off, mitigated by rate limiting. The stricter alternative ("check your inbox" with an
  email verification flow) needs email delivery, which is out of scope for now.

### Rate limiting

Bucket4j token bucket on `POST /api/v1/auth/**`, 10 requests per minute per client IP by
default, returning `429` with `Retry-After`. State is in-memory (Caffeine, bounded and expiring).

### Transport

The refresh token travels in the JSON body, not in a cookie. Because no credential is sent
automatically by the browser, CSRF protection is unnecessary and disabled. If a browser client
later stores the refresh token in an `HttpOnly; Secure; SameSite=Strict` cookie, CSRF protection
must be enabled for `/auth/refresh` and `/auth/logout`.

## Consequences

- ✅ No session lookup for authenticated requests; logout and theft response still work.
- ✅ A leaked database does not leak usable refresh tokens or passwords.
- ⚠️ Access tokens stay valid up to 15 min after logout. This is accepted; shorten the TTL if
  needed.
- ⚠️ In-memory rate limiting is per instance. With N instances the effective limit is N×. Move
  buckets to Redis (Bucket4j has a Redis backend) when running more than one instance.
- ⚠️ Expired or revoked refresh tokens accumulate. A scheduled cleanup job is planned in the
  hardening phase.
- ⚠️ Sessions slide: each rotation grants 7 more days. An absolute family lifetime can be added
  if required.

## Alternatives considered

- **Server-side sessions (Spring Session + Redis).** Simple revocation, but a new
  infrastructure dependency and a lookup on every request.
- **Long-lived JWT only.** Cannot be revoked; a leak is valid until expiry.
- **External IdP (Keycloak, Auth0, Cognito).** The right choice for SSO/MFA in production. Not
  chosen here because owning the flow is part of the project's goal. Switching later only changes
  the decoder configuration (issuer URI + JWKS).
