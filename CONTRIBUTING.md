# Contributing

Thanks for your interest! This project is a portfolio piece, but issues and pull requests are
welcome. [AGENTS.md](AGENTS.md) lists the project rules in one place, for humans and AI agents alike.

## Setup

Requirements: **JDK 25** and **Docker** (for PostgreSQL and the Testcontainers integration tests).

```bash
cp .env.example .env    # set POSTGRES_PASSWORD and JWT_SECRET (openssl rand -base64 32)
docker compose up -d    # PostgreSQL
./mvnw spring-boot:run  # API on http://localhost:8080
./scripts/seed.sh       # optional demo data
```

## Workflow

1. Open an issue first for anything larger than a small fix, so the approach can be agreed.
2. Branch from `main`: `feat/booking-reminders`, `fix/etag-parsing`, …
3. Keep changes focused. A pull request should do one thing.
4. Run the full check before pushing:

   ```bash
   ./mvnw spotless:apply   # format (google-java-format)
   ./mvnw verify           # format check, unit + integration tests, coverage gate (≥ 80 % lines)
   ```

5. Open the pull request. CI must pass: build and tests, secret scan, dependency and image scans,
   and the container smoke test.

## Conventions

- **Language:** code, identifiers, commits and docs in English (`README.es.md` is the only
  Spanish file).
- **Commits:** [Conventional Commits](https://www.conventionalcommits.org/), e.g.
  `feat(booking): add booking reminders`, `fix(resource): reject blank names`.
- **Architecture:** respect the module boundaries in [docs/architecture.md](docs/architecture.md).
  `ArchitectureTest` fails the build otherwise.
- **Errors:** expected failures extend `ApplicationException` with a stable `code`.
- **Database:** never edit an applied migration; add `V<n+1>__description.sql`. Put invariants
  in the schema (constraints) when the database can enforce them.
- **Tests:** unit tests (`*Test`) must not need Docker; integration tests (`*IT`) use real
  PostgreSQL. Bug fixes come with a test that fails without the fix.
- **API changes:** regenerate the contract and commit it with the change:
  `./mvnw verify -Dit.test=OpenApiContractIT -Dopenapi.update=true`.
- **Decisions:** a significant design decision gets an ADR in `docs/adr/` (next number, never
  rewritten; supersede instead).

## Security issues

Do not open public issues for vulnerabilities; see [SECURITY.md](SECURITY.md).
