# Project structure

```
assetproof/
├── backend/                         Spring Boot modular monolith (Java 17, Maven)
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│       ├── main/java/com/assetproof/
│       │   ├── AssetProofApplication.java
│       │   ├── config/              AppProperties (typed env config), OpenAPI, scheduling switch
│       │   ├── security/            JWT service + filter, SecurityConfig, AccessPolicy (role/location rules),
│       │   │                        AuthController/AuthService (register, login, logout, password, MCP tokens),
│       │   │                        login throttling, password policy
│       │   ├── common/              ApiResponse envelope, ApiException, GlobalExceptionHandler, PageResponse, health
│       │   ├── organisation/        Organisation entity, details endpoint, OrganisationClock (org-local "today")
│       │   ├── location/            Locations (FR-003)
│       │   ├── user/                Users, roles, user-location assignments, temporary passwords (FR-004)
│       │   ├── asset/               Asset register, status changes, service history (FR-005, FR-017, FR-022)
│       │   ├── maintenance/         Schedules, RecurrenceCalculator, WorkOrderGenerationService, MaintenanceScheduler
│       │   ├── workorder/           Work orders, lifecycle state machine, notes, submissions, reviews (FR-008–FR-015)
│       │   ├── inspection/          Checklist items, results, inspection endpoints, repair creation (FR-011, FR-012)
│       │   ├── dashboard/           Summary, overdue, upcoming, pending review (FR-016)
│       │   ├── audit/               Append-only audit log, audit endpoint (FR-018)
│       │   └── mcp/                 MCP JSON-RPC endpoint and tool registry (FR-020)
│       ├── main/resources/
│       │   ├── application.yml      All settings, secrets via environment variables
│       │   └── db/migration/        Flyway migrations (V1__core_schema.sql)
│       └── test/
│           ├── java/com/assetproof/ Unit tests (*Test) and Testcontainers integration tests (*IT)
│           └── sql/                 Database constraint tests (psql)
├── frontend/                        React + TypeScript (Vite)
│   ├── Dockerfile, nginx.conf       Production image; nginx proxies /api and /mcp to the backend
│   ├── playwright.config.ts, e2e/   Browser end-to-end tests
│   └── src/
│       ├── app/                     App shell, routing, route guards
│       ├── components/              Shared UI: layout, buttons, badges, modals, tables, toasts, page states
│       ├── pages/                   Page-level screens (dashboard, assets, schedules, work orders, users, …)
│       ├── features/
│       │   ├── auth/                AuthContext (session, sign-in, forced password change)
│       │   ├── assets/              Asset form, history timeline
│       │   ├── schedules/           Schedule form and table
│       │   ├── workorders/          Work-order form and action bar (assign, start, submit, review, …)
│       │   └── inspections/         Checklist editor and results panel
│       ├── services/                REST client (http.ts) and typed endpoints (api.ts)
│       ├── hooks/                   Shared data hooks
│       ├── types/                   API types
│       └── utils/                   Formatting, permission matrix
├── scripts/smoke-test.mjs           End-to-end API + MCP smoke test against a running backend
├── docs/                            This documentation
├── docker-compose.yml               PostgreSQL + backend + frontend
├── .env.example
└── SRS_IMPLEMENTATION_STATUS.md
```

## Module rules

- Each backend module owns its entities, repositories, services and controllers.
- Business rules live in services. Controllers and MCP tools only translate input and call services, so REST and MCP
  can never diverge (BR-023).
- Every query is scoped by the caller's organisation ID taken from the verified token, never from the request.
- `AccessPolicy` is the single place for role and location authorisation.
