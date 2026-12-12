# AssetProof

Equipment maintenance and inspection management for schools, colleges, hotels, gyms and other small facilities.
Register equipment, plan recurring maintenance, let the system generate work orders when they fall due, assign
technicians, record inspections, review submissions and keep a complete service history. Authorised users can do
all of this from the web dashboard or by asking **Claude** through the built-in MCP endpoint.

> Specification: [`docs/SRS.md`](docs/SRS.md) · Requirement-by-requirement status: [`SRS_IMPLEMENTATION_STATUS.md`](SRS_IMPLEMENTATION_STATUS.md)

## Stack

| Layer | Technology |
|---|---|
| Backend | Java 17, Spring Boot 3.3 (Web, Data JPA, Security, Validation), modular monolith |
| Database | PostgreSQL 16, Flyway migrations |
| Auth | Stateless JWT (HMAC, jjwt 0.12) for the web app and the MCP connection |
| MCP | Remote MCP server, Streamable HTTP transport, at `/mcp` in the same Spring Boot app |
| Frontend | React 18, TypeScript, Vite, React Router, TanStack Query |
| Tests | JUnit 5, Spring Boot Test, Testcontainers, Vitest, React Testing Library, Playwright |

AssetProof performs **no AI inference** and stores no AI provider keys. Claude is an external client.

## Run it locally

### Option A: Docker Compose (whole stack)

```bash
cp .env.example .env
# set JWT_SECRET, for example:  echo "JWT_SECRET=$(openssl rand -base64 48)" >> .env
docker compose up --build
```

Open http://localhost:8081 and register your organisation. The API is also on http://localhost:8080.

### Option B: run the pieces yourself (macOS / Linux)

Prerequisites: Java 17 or newer (tested on 17-compatible builds with JDK 21 and JDK 25), Maven 3.9+, Node 20+,
PostgreSQL 16 (or `docker compose up db`).

```bash
# 0. Local settings (once). The backend reads .env from the project root or backend/, so this also
#    works when you start it from VS Code. Real environment variables override the file. Never commit .env.
cp .env.example .env
sed -i.bak "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -base64 48)|" .env && rm .env.bak

# 1. Database
createuser -P assetproof          # password: assetproof (or set DB_PASSWORD)
createdb -O assetproof assetproof

# 2. Backend (Flyway creates the schema on start)
cd backend
mvn spring-boot:run               # http://localhost:8080  (health: /api/v1/health, API docs: /api/v1/docs)

# 3. Frontend (new terminal)
cd frontend
npm install
npm run dev                       # http://localhost:5173  (proxies /api and /mcp to :8080)
```

Then run the end-to-end smoke test against the running backend:

```bash
node scripts/smoke-test.mjs       # 52 checks: workflow, permissions, isolation, MCP
```

## Configuration

All secrets and environment-specific settings come from environment variables (see [`.env.example`](.env.example)).

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/assetproof` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `assetproof` / `assetproof` | Database credentials |
| `JWT_SECRET` | *(random per process, with a warning)* | **Required in every shared environment.** Base64, at least 32 bytes |
| `JWT_ACCESS_TOKEN_MINUTES` | `720` | Web session lifetime |
| `JWT_MCP_TOKEN_DAYS` | `90` | Claude connection token lifetime |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated browser origins |
| `SCHEDULER_ENABLED` | `true` | Run automatic work-order generation |
| `SCHEDULER_CRON` | `0 */15 * * * *` | Generation schedule (Spring cron, 6 fields) |
| `SCHEDULER_RUN_ON_STARTUP` | `true` | Also run once when the app starts |
| `VITE_API_BASE_URL` | *(empty)* | Frontend build only: backend origin when hosted separately |

## Connect Claude

1. Sign in, open **Settings → Connect Claude** and click **Generate connection token**.
2. Add the server to Claude Code with the command shown on that page:

   ```bash
   claude mcp add --transport http assetproof https://your-host/mcp --header "Authorization: Bearer <token>"
   ```

3. Ask Claude things like *“Register a 250 kVA generator GEN-002 at Main campus and schedule a monthly service starting
   next Monday”* or *“What work is overdue at the sports complex?”*

Claude acts as you, with your role and location permissions. Every change it makes is validated by the same services
as the web app and is recorded in the audit history with the channel **MCP**. Tokens can be revoked from the same page.
Clients that require OAuth for remote connectors are not supported yet (see limitations).

## Users and roles

| Role | Can do |
|---|---|
| **Admin** | Everything in the organisation: locations, users, assets, schedules, work, reviews, audit history |
| **Facility Manager** | Assets, schedules and work at assigned locations; assign, review, approve, return, reopen |
| **Technician** | View and carry out assigned work, record checklist results, submit for review |
| **Viewer** | Read-only dashboard, assets, schedules, work orders and history at assigned locations |

New users are created by an Admin with a temporary password, which must be changed at first sign-in.

## Tests

```bash
cd backend  && mvn verify         # unit tests + Testcontainers integration tests (Docker required)
cd frontend && npm test           # Vitest component and unit tests
cd frontend && npx playwright install chromium   # once, downloads the test browser
cd frontend && npm run e2e        # Playwright, against a running stack (E2E_BASE_URL)
psql -d <fresh db> -f backend/src/test/sql/schema_constraints_test.sql   # database constraint tests
```

What was run and with what result is recorded in [`docs/TESTING.md`](docs/TESTING.md).

## Documentation

| Document | Contents |
|---|---|
| [docs/SRS.md](docs/SRS.md) | Approved requirements |
| [docs/PROJECT_STRUCTURE.md](docs/PROJECT_STRUCTURE.md) | Folders and modules |
| [docs/API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md) | REST endpoints and MCP tools |
| [docs/DATABASE_DESIGN.md](docs/DATABASE_DESIGN.md) | Schema, constraints, indexes |
| [docs/IMPLEMENTATION_PLAN.md](docs/IMPLEMENTATION_PLAN.md) | Phase-by-phase tasks and status |
| [docs/TESTING.md](docs/TESTING.md) | Test suites and results |
| [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) | Production deployment |
| [docs/CHANGELOG.md](docs/CHANGELOG.md) | Decisions and changes |

## Known limitations

- MCP authentication uses Bearer tokens. Claude clients that only support OAuth-based remote connectors need an OAuth
  authorisation server in front of `/mcp` (future work).
- Login throttling is in memory (per instance). Use a shared store when running several backend instances.
- Email/SMS notifications, attachments, QR codes and PDF reports are out of MVP scope (SRS 2.2).
