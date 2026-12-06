# Server instructions

- Work from `server/` with Java 21 and the Maven wrapper (`./mvnw` or `./mvnw.cmd` on Windows).
- Keep the modular monolith organized by domain. Match nearby Spring Boot controllers, DTOs, validation, errors and configuration. Prefer straightforward Java and reuse existing application operations.
- Use Spring Data JPA for entity operations, `JdbcClient` for explicit SQL and `JdbcTemplate` for batch writes. Keep financial rules in the shared domain logic and distinguish recorded facts from projections and market observations.
- Scope financial operations to the owning account. Keep transaction boundaries and lock ordering explicit, and preserve them when changing a write path.
- Use unit tests for deterministic rules and focused integration tests for SQL, transactions and security. Use independently calculated expectations for financial results.
- Apply formatting with `./mvnw spotless:apply` and check with `./mvnw spotless:check`. Use `./mvnw compile` or `./mvnw -Dtest=TestClass test` for focused checks and `./mvnw verify` for the full build. Point database-backed tests at dedicated local PostgreSQL using the [database setup](../README.md#database-setup).

Consult [investment accounting and Flyway preflights](../docs/engineering/investment-core.md) for ledger or migration changes, [reporting requirements](../docs/engineering/dashboard-backend-requirements.md) for valuation changes, the [market-data runbook](../docs/engineering/market-data.md) for imports and sources, and [backend logging standards](../docs/engineering/backend-logging-standards.md) for events and sensitive data.
