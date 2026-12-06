# Repository instructions

This is a solo-maintained personal finance tracker. Prefer simple, correct, secure and maintainable solutions that fit the product.

- Start by reading comparable code and follow the repository's established structure, naming and conventions. Change a pattern deliberately when it solves a concrete problem.
- Read [server/AGENTS.md](server/AGENTS.md) for the Spring Boot API and [web/AGENTS.md](web/AGENTS.md) for the React client. Keep both aligned when the API contract changes. See the [README](README.md) for setup and builds.
- Preserve authoritative financial records, stable IDs, ownership boundaries, applied migrations and verified backups. Exercise writes and migrations on dedicated local databases or restored copies.
- Prefer scoped `rg` searches and use language-aware tools for symbol navigation. Use Context7 to resolve libraries and look up current official documentation by concept.
- Run relevant formatting and verification explicitly. Test observable behavior and financial rules, and add permanent tests when they close a meaningful regression gap.
- Review the diff and preserve unrelated changes and the existing Git index. Stage selectively when requested. Commit, push, connect to production or deploy only when authorized.

For investment changes, consult [accounting and database rollout](docs/engineering/investment-core.md) or [valuation and reporting](docs/engineering/dashboard-backend-requirements.md) as applicable. For historical imports and source handling, see the [market-data runbook](docs/engineering/market-data.md).
