# Server instructions

- Work from `server/` with Java 21. Use `./mvnw` on Linux or `./mvnw.cmd` on Windows.
- Apply Java formatting with `./mvnw spotless:apply`. Check it without editing source with `./mvnw spotless:check`.
- Use `./mvnw compile` for a focused compilation check, `./mvnw -DskipTests verify` for packaging verification, and `./mvnw -Dtest=TestClass test` for relevant automated tests.
- Keep controllers, models, services, and repositories in their owning domain. Direct cross-domain references are fine. Use Spring Data JPA for entity operations and straightforward queries, JdbcClient for explicit projections and aggregations, and JdbcTemplate for batch writes.
- Scope portfolio, position, and trade operations to resources owned by the authenticated account. The investment trade calculator owns cost basis and realized profit. Trade writes and latest-recorded undo replay under the same owned portfolio lock.
- Flyway starts empty PostgreSQL 15 databases at B14. Preserve existing migration contents. Use V18 and later for new schema changes, and run the relevant [rollout preflight](../docs/engineering/investment-core.md) on a restored copy before deploying.
- Point `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` at a dedicated local PostgreSQL test database for `./mvnw test`. Flyway initializes it if empty. See the [database setup](../README.md#database-setup).
- Package the API-only JAR with `./mvnw clean package`. Build and serve `web/` independently.
- Keep reporting currency scopes, valuation coverage and exact execution decimal strings aligned with [investment reporting](../docs/engineering/dashboard-backend-requirements.md).
- Follow [docs/engineering/backend-logging-standards.md](../docs/engineering/backend-logging-standards.md) for logging levels, structured events, MDC correlation, and sensitive-data restrictions.

## Backend testing

- Prioritize financial and accounting rules, including portfolio cost basis, profit and loss, cash flow, recurring transactions, currency conversion, and monetary precision. Cover meaningful risks in authorization, account data isolation, data integrity, transaction consistency, imports, persistence, and security.
- Use pure unit tests for deterministic business rules. Use focused integration tests when correctness depends on SQL, persistence, transactions, or Spring Security.
- Skip tests for trivial CRUD, accessors, straightforward mappings, and simple DTOs. Avoid mocks that only assert internal calls, tests that duplicate framework guarantees or repeat coverage across layers, and one test class per production class.
- Add testing abstractions or infrastructure only when they solve a demonstrated need.
