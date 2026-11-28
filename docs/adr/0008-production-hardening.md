# ADR-0008: Production hardening: container image, HTTP security headers, CORS and supply-chain scanning

- **Status:** Accepted
- **Date:** 2026-11-28

## Context

The API is functionally complete. Before anyone runs it outside a laptop it needs:

- A container image that is small, reproducible and runs with least privilege.
- Safe HTTP defaults for browsers.
- Automated detection of leaked secrets and vulnerable dependencies.
- Housekeeping for data that only grows (expired refresh tokens).

## Decision

### Container image (`Dockerfile`)

| Choice | Why |
|---|---|
| Multi-stage: JDK + Maven to build, **JRE Alpine** to run | Compilers and build tools never ship; a smaller attack surface |
| Base images **pinned by digest** | Reproducible builds; Dependabot (`docker` ecosystem) proposes updates as reviewable PRs |
| Spring Boot **layered extraction** | Dependencies change rarely; a code change rebuilds and ships only the last layer |
| **Non-root user with a fixed UID** (10001) | Satisfies `runAsNonRoot` policies; a compromised process cannot modify the image |
| Exec-form `ENTRYPOINT` (java is PID 1) | Receives `SIGTERM` directly, so graceful shutdown works (verified: "Graceful shutdown complete") |
| `MaxRAMPercentage=75`, `ExitOnOutOfMemoryError` | Heap follows the container limit; on OOM the process exits and gets restarted instead of degrading |
| `HEALTHCHECK` on `/actuator/health/liveness` | `docker compose --wait` and plain Docker know when the app is up |

`compose.yaml` profile `app` runs it with a **read-only root filesystem**, `tmpfs` for `/tmp`,
`cap_drop: ALL`, `no-new-privileges` and a memory limit.

### HTTP security headers (OWASP Secure Headers Project)

| Header | Value | Purpose |
|---|---|---|
| `Content-Security-Policy` | `default-src 'none'; frame-ancestors 'none'` | An API response can never load or run anything if a browser renders it |
| `X-Content-Type-Options` | `nosniff` | No MIME sniffing of JSON into HTML |
| `X-Frame-Options` | `DENY` | No clickjacking (legacy browsers; CSP covers modern ones) |
| `Referrer-Policy` | `no-referrer` | No URL leakage |
| `Permissions-Policy` | camera, microphone and geolocation disabled | Powerful browser features are off |
| `Strict-Transport-Security` | 1 year, `includeSubDomains`, **HTTPS only** | Forces TLS once a browser has seen it |
| `Cache-Control` | `no-store` | No caching of authenticated data |

The strict CSP is skipped for the Swagger UI, which needs its own scripts. In production you can
disable the UI with `SWAGGER_UI_ENABLED=false`.

### CORS

Exact origins only, from `CORS_ALLOWED_ORIGINS`; wildcards are rejected at startup. The default
is no cross-origin access. Credentials are not allowed, since there are no cookies. `ETag`,
`Location`, `Retry-After` and `X-Request-Id` are exposed so browser clients can use conditional
updates and quote request ids.

### Client IP behind a proxy

`FORWARD_HEADERS_STRATEGY` defaults to `none`. Trusting `X-Forwarded-For` while exposed directly
would let any client spoof its IP and bypass the per-IP rate limit. Set it to `native` behind a
reverse proxy; Tomcat then trusts those headers only from private-network addresses.

### Supply-chain and code scanning in CI

| Check | Tool | Gate |
|---|---|---|
| Secrets in the **whole git history** | gitleaks (`.gitleaks.toml` allowlists only the test-profile key) | Any finding fails |
| Vulnerable dependencies | Trivy `fs` over the resolved Maven tree | HIGH/CRITICAL **with a fix available** fails |
| Vulnerable image (OS + jars) | Trivy `image` | Same |
| Code vulnerabilities | CodeQL `security-and-quality`, on push, PR and weekly | Results in the Security tab |
| Image actually works | `docker compose --wait`, health check, UID check | Must become healthy |

Scanners run as **containers pinned by digest**, not as third-party actions referenced by tag.
A tag can be moved: in 2026 attackers rewrote the tags of a popular security-scanner action. A
digest cannot be moved.

`--ignore-unfixed` is deliberate: a gate that fails on vulnerabilities nobody can fix yet
trains people to ignore it.

### Expired refresh token purge

`RefreshTokenCleanupJob` deletes tokens that expired more than a day ago, daily at 03:15 UTC. It
works in batches of 5,000, each in its own transaction, served by `ix_refresh_token_expires_at`.
**Revoked but unexpired tokens are kept**, because reuse detection needs them to recognize a
replayed token and revoke its family.

## Consequences

- ✅ A reproducible, non-root image, verified end to end in CI before merge.
- ✅ Leaks and known-vulnerable dependencies block the build instead of being found later.
- ⚠️ Pinned digests must be updated; Dependabot opens the PRs, a human merges them.
- ⚠️ With several instances, each one runs the purge job. The deletes are idempotent, so this is
  only redundant. Add ShedLock if it ever matters.
- ⚠️ No image signing or SBOM publication yet. The next steps would be `cosign` signing and an
  SBOM attestation when the image is pushed to a registry. There is no registry or deployment
  target yet, on purpose.

## Alternatives considered

- **Buildpacks (`spring-boot:build-image`).** Good defaults with no Dockerfile, but less transparent
  to review and harder to explain line by line in a portfolio.
- **Distroless runtime.** Even smaller and without a shell, but then the `HEALTHCHECK` needs a
  custom probe. Alpine with BusyBox `wget` is the pragmatic middle ground.
- **OWASP Dependency-Check.** Slower and noisier than Trivy, and it needs an NVD API key to be
  reliable.
