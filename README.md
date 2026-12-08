# Portfolio & Analytics Platform

A personal finance and investment tracker for recording trades, managing portfolios, and reviewing performance across currencies.

## Local development

Install JDK 21 and Node.js 24 with npm. The Maven wrapper downloads Maven on first use. If toolchain detection misses JDK 21, set `JAVA21_HOME` to its installation directory.

The [market collector](market-collector/README.md) is an independent Python service for on-demand BIST daily bulletins. It can run locally with fixtures and has its own Docker image.

### Database setup

Use PostgreSQL 15. The bootstrap was verified on PostgreSQL 15.19. Create an empty local database owned by a local application login. For example, with an existing `stocks_app` role, run this from a terminal with the PostgreSQL client installed.

```sh
createdb --host localhost --username postgres --owner stocks_app stocks
```

Set the datasource variables in the terminal or IDE that starts Spring.

| Variable | Value |
| --- | --- |
| `DB_URL` | PostgreSQL JDBC URL, for example `jdbc:postgresql://localhost:5432/stocks` |
| `DB_USERNAME` | Local database owner, for example `stocks_app` |
| `DB_PASSWORD` | Local database password |

Starting Spring applies `B14__baseline.sql` and later versioned migrations to an empty database. Flyway records them in `public.flyway_schema_history`, then Hibernate validates the schema. The baseline loads countries, currencies, and markets. For a local database with BIST and ECB history, follow the [market-data recovery guide](docs/engineering/market-data.md#local-recovery). Use the [investment rollout guide](docs/engineering/investment-core.md) to preflight an existing database.

### Signing keys

Set `RSA_PRIVATE_KEY` and `RSA_PUBLIC_KEY` to the `file:` URLs of a matching RSA signing pair of at least 2048 bits in the terminal or IDE that starts Spring. Use a PKCS#8 private PEM and a public PEM. Startup verifies that the configured keys can sign and verify together. This example generates a pair in a private directory outside the repository.

```sh
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out signing.pem
openssl pkey -in signing.pem -pubout -out verification.pem
```

Use separate local development and test key pairs. The backend and database-backed tests require explicit key locations. Production requires deployment-provisioned files with access restricted to the application process. Confirm the deployed signing pair and coordinate any replacement before rollout.

### Start the application

On Linux, start the backend from the repository root.

```sh
cd server
./mvnw spring-boot:run
```

In Windows PowerShell, use the Windows wrapper.

```powershell
cd server
.\mvnw.cmd spring-boot:run
```

In a second terminal, start the frontend from the repository root.

```sh
cd web
npm ci
npm run dev
```

Run `npm ci` on initial setup and when the lockfile changes. Use `npm.cmd` in PowerShell if the execution policy blocks `npm.ps1`.

Spring listens on `http://localhost:8080` and Vite on `http://localhost:5173`. Use that frontend origin for local authentication because Spring's CORS configuration allows it explicitly. Vite reads the API origin from `web/.env.development`. Use the ignored `web/.env.development.local` file to override it.

### External integrations

Email and password sign-in needs only the app and database. The hosted integrations are optional for ordinary local development.

- Google sign-in uses `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` on the backend. The ID must match the frontend's Google OAuth provider.
- The scheduled exchange-rate job uses ECB reference fixings. BIST quote jobs contact their configured providers. Set `market-updater.markets.bist.enabled=false` to disable BIST quote jobs locally.
- Scheduled daily closing-price synchronization (`app.market-data.daily-sync`) consumes the independent [market collector](market-collector/README.md) separately from current quote jobs and is disabled by default (`MARKET_DAILY_SYNC_ENABLED=false`, `BIST_DAILY_SYNC_ENABLED=false`). Set `MARKET_COLLECTOR_BASE_URL` to point at the collector service (default `http://127.0.0.1:8081`).
- New BIST positions require a reviewed catalog. Use the verified local market-data backup for clean development setup. [Market data setup](docs/engineering/market-data.md#local-recovery)

Keep secrets in the server environment.

### Formatting and verification

| Task | Command |
| --- | --- |
| Apply frontend formatting | `npm run format` from `web/` |
| Check frontend formatting and lint | `npm run check` from `web/` |
| Check frontend types | `npm run typecheck` from `web/` |
| Build the frontend, including type checking | `npm run build` from `web/` |
| Apply or check Java formatting | `./mvnw spotless:apply` or `./mvnw spotless:check` from `server/` |
| Compile Java or verify the package | `./mvnw compile` or `./mvnw -DskipTests verify` from `server/` |
| Run a focused backend test | `./mvnw -Dtest=TestClass test` from `server/` |
| Run the full backend suite | `./mvnw test` from `server/` with the datasource variables pointing to a dedicated local PostgreSQL test database |

In PowerShell, replace `./mvnw` with `.\mvnw.cmd`. Flyway initializes an empty test database when `ServerTests` starts the Spring context. Use the production build or the standalone TypeScript check based on what changed.

### OpenAPI

With Spring running the current backend code at `http://localhost:8080`, run `npm run generate:openapi` from `web/`. It reads `/v3/api-docs` and updates `web/src/api/schema.d.ts`. Review the generated diff and verify its consumers when an API contract changes.

### Troubleshooting

- **Spring fails to start or validate the schema** — Check the datasource variables and the first PostgreSQL, Flyway, or Hibernate error in the backend console. For migration issues, check the target database and its Flyway history before making changes.
- **API request fails** — Check the URL, status, and response in the browser Network panel. Match the response's `X-Request-Id` with the Spring console logs. Validation responses include field details.
- **Sign-in or refresh fails** — Confirm Vite is on port 5173. Check the refresh status and cookie in the Network panel. For Google sign-in, check the client configuration and the backend's authentication event.
- **Integration or query fails** — Check the corresponding backend event. Use `LOG_LEVEL=DEBUG` for application diagnostics or `SQL_LOG_LEVEL=DEBUG` to see SQL locally.

## Production builds

Cloudflare Pages serves the frontend. The repository builds it with `npm ci` and `npm run build` in `web/`, produces `web/dist`, and supplies the SPA fallback in `web/public/_redirects`. Set the browser-visible `VITE_API_BASE_URL` at build time when the API uses a separate origin.

Dokploy runs the backend image. The root [Dockerfile](Dockerfile) builds the Spring Boot jar and exposes port 8080. Build it locally with `docker build -t borsa .` from the repository root. Supply `SPRING_PROFILES_ACTIVE=prod`, the datasource settings, and the [deployment signing-key locations](#signing-keys).

Before rollout, confirm the deployed datasource still targets the existing database, Flyway is enabled, and the application role can access `public.flyway_schema_history` and apply migrations. Validate the existing history and run the applicable preflight on a restored copy before upgrading through V21. A database with successful V1–V14 history validates its applied migrations and skips B14. Automatic baselining of nonempty databases and Flyway clean are disabled. [Investment migration and preflight instructions](docs/engineering/investment-core.md).

Build the Spring Boot JAR with `./mvnw clean package` from `server/`. The JAR is API-only. The frontend build is served independently.

See [investment reporting](docs/engineering/dashboard-backend-requirements.md) for metrics, reporting timezone, FX and coverage policy, and production data prerequisites.

### Live Demo

A live demo of the platform is available at: [https://borsa.canverse.dev](https://borsa.canverse.dev)

- Demo Account
    - Email: demo2@gmail.com
    - Password: 12345678

### Screenshots

![dashboard.png](docs/screenshots/dashboard.png)
![positions.png](docs/screenshots/positions.png)
![trades.png](docs/screenshots/trades.png)
![portfolio-1.png](docs/screenshots/portfolio-1.png)
