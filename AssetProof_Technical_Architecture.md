# AssetProof – Technical Architecture

Version 1.0.0 · Prepared December 2026 · Verified against the source code in `backend/`, `frontend/`, `docker-compose.yml` and the Flyway migration `V1__core_schema.sql`.

Diagrams are written in Mermaid. They render in GitHub, GitLab, VS Code (with a Mermaid preview extension) and most Markdown viewers. Rendered PNG copies are in `diagrams/` next to this file.

---

## 1. Overview

AssetProof is an equipment maintenance and inspection management system for small facilities such as schools, colleges, hotels, gyms and clinics. It is built as a **modular monolith**: one Spring Boot backend that serves a REST API and a Model Context Protocol (MCP) endpoint, one React single-page application, and one PostgreSQL database.

| Concern | Decision |
|---|---|
| Deployment unit | One backend JAR (or container) + one static frontend bundle (or nginx container) + PostgreSQL |
| Multi-tenancy | Shared database, every business row carries `organisation_id`; composite foreign keys stop cross-tenant links |
| Authentication | Stateless JWT bearer tokens (no server sessions, no cookies) |
| Authorisation | Four roles plus per-location access, enforced in the service layer (`AccessPolicy`) |
| AI integration | Built-in MCP server at `/mcp`; Claude is an **external** client. The application makes no AI inference calls and stores no AI provider keys |
| Schema management | Flyway owns the schema; Hibernate runs with `ddl-auto: none` |
| Deletion policy | No physical deletes of business records; assets are retired or deactivated, users deactivated, work orders cancelled |

## 2. System context and containers

```mermaid
flowchart LR
  B["Web browser<br/>React 18 + TypeScript SPA"]
  C["Claude (MCP client)<br/>e.g. Claude Code"]
  subgraph Backend["Spring Boot 3.3 backend (port 8080)"]
    direction TB
    F["Spring Security +<br/>JwtAuthenticationFilter"]
    R["REST controllers<br/>/api/v1/*"]
    M["MCP endpoint POST /mcp<br/>McpToolRegistry (23 tools)"]
    J["MaintenanceScheduler<br/>(cron, every 15 min)"]
    S["Service layer<br/>assets, schedules, work orders,<br/>users, locations, dashboard, audit"]
    P["Spring Data JPA /<br/>JDBC repositories"]
    F --> R
    F --> M
    R --> S
    M --> S
    J --> S
    S --> P
  end
  DB[("PostgreSQL 16<br/>Flyway migration V1")]
  B -- "JSON + Bearer access token" --> F
  C -- "JSON-RPC + Bearer MCP token" --> F
  P --> DB
```

| Container | Technology | Port | Responsibility |
|---|---|---|---|
| Web application | React 18, TypeScript 5, Vite 5, React Router 6, TanStack Query 5 | 5173 (dev) / 80 in nginx (8081 in Compose) | User interface, role-based navigation, forms, client-side validation |
| Backend | Java 17 target, Spring Boot 3.3.5 (Web, Security, Data JPA, Validation, Actuator), jjwt 0.12.6, springdoc-openapi 2.6.0, Lombok | 8080 | REST API, MCP endpoint, business rules, scheduler, audit |
| Database | PostgreSQL 16 | 5432 | Persistent storage, integrity constraints, append-only audit trigger |
| Claude (external) | Any MCP client that supports Streamable HTTP with a bearer header, for example Claude Code | n/a | Calls AssetProof tools on the user's behalf |

In development the Vite dev server proxies `/api` and `/mcp` to `http://localhost:8080`, so the browser talks to one origin. In Docker Compose, nginx in the frontend container does the same and adds security headers (CSP, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`).

## 3. Backend structure

Package `com.assetproof`, one package per business module:

| Package | Main classes | Responsibility |
|---|---|---|
| `security` | `SecurityConfig`, `JwtAuthenticationFilter`, `JwtService`, `AuthService`, `AuthController`, `AccessPolicy`, `LoginAttemptService`, `PasswordPolicy`, `CurrentUser` | Registration, sign-in, tokens, password rules, login throttling, role and location checks |
| `organisation` | `Organisation`, `OrganisationController`, `OrganisationClock` | Tenant record; "today" in the organisation's time zone |
| `location` | `Location`, `LocationService`, `LocationController` | Sites of an organisation |
| `user` | `User`, `Role`, `UserLocation`, `UserService`, `UserController` | Users, roles, location access, temporary passwords |
| `asset` | `Asset`, `AssetService`, `AssetHistoryService`, `AssetController` | Equipment register, status changes, service history |
| `maintenance` | `MaintenanceSchedule`, `FrequencyType`, `RecurrenceCalculator`, `ScheduleService`, `WorkOrderGenerationService`, `MaintenanceScheduler`, `ScheduleController` | Recurring schedules and automatic work-order generation |
| `workorder` | `WorkOrder`, `WorkOrderStatus`, `WorkType`, `Priority`, `WorkOrderService`, `WorkOrderController`, DTO/record classes, note/submission/review repositories | Work-order lifecycle, notes, submissions, reviews, repairs |
| `inspection` | `ChecklistItem`, `InspectionResult`, `InspectionController` | Checklists and PASS / FAIL / N/A results |
| `dashboard` | `DashboardService`, `DashboardController` | Summary counts, overdue, upcoming and pending-review lists (native SQL via `NamedParameterJdbcTemplate`) |
| `audit` | `AuditLog`, `AuditService`, `AuditController` | Append-only audit trail with channel `WEB`, `MCP` or `SYSTEM` |
| `mcp` | `McpController`, `McpToolRegistry`, `McpTool`, `JsonSchema` | JSON-RPC 2.0 MCP server and the 23 tool definitions |
| `common` | `ApiResponse`, `ApiException`, `GlobalExceptionHandler`, `PageResponse`, `HealthController` | Response envelope, error mapping, paging, health |
| `config` | `AppProperties`, `OpenApiConfig`, `SchedulingConfig` | Typed configuration, OpenAPI metadata, scheduler toggle |

### 3.1 Request path

1. `JwtAuthenticationFilter` reads the `Authorization: Bearer` header, verifies the HMAC signature, issuer and expiry, loads the user, and rejects the token if the user is deactivated or the token's version no longer matches (after logout, password change or revocation). An `mcp` token is accepted only on `/mcp`; on the REST API it gets 401.
2. Spring Security permits only the public endpoints without authentication (register, login, health, API docs). CSRF protection is disabled because no cookies are used; CORS allows only the origins in `CORS_ALLOWED_ORIGINS`.
3. A controller binds the request to an explicit request record (no entity binding, so no mass assignment) validated with Bean Validation.
4. The service method checks permissions through `AccessPolicy` (role, organisation and location), applies the business rules, writes through repositories inside one transaction, and records an audit entry.
5. `GlobalExceptionHandler` turns any `ApiException` or validation error into the standard error envelope; unexpected errors become a generic 500 without internals.

### 3.2 Work-order state machine

`WorkOrderStatus` defines the allowed transitions and is unit-tested (`WorkOrderStatusTest`).

```mermaid
stateDiagram-v2
  [*] --> OPEN
  OPEN --> ASSIGNED : assign
  ASSIGNED --> IN_PROGRESS : start
  IN_PROGRESS --> ON_HOLD : hold
  ON_HOLD --> IN_PROGRESS : resume
  IN_PROGRESS --> SUBMITTED : submit
  SUBMITTED --> COMPLETED : approve
  SUBMITTED --> IN_PROGRESS : return
  COMPLETED --> IN_PROGRESS : reopen
  OPEN --> CANCELLED : cancel
  ASSIGNED --> CANCELLED : cancel
  IN_PROGRESS --> CANCELLED : cancel
  ON_HOLD --> CANCELLED : cancel
```

Overdue is never stored. It is derived from status (OPEN, ASSIGNED, IN_PROGRESS, ON_HOLD) and a due date before today in the organisation's time zone, both in Java (`WorkOrder.isOverdue`) and in the dashboard SQL.

### 3.3 Scheduling and automatic generation

- `MaintenanceScheduler` runs `WorkOrderGenerationService` on a Spring cron expression (`SCHEDULER_CRON`, default every 15 minutes) and once at start-up (`SCHEDULER_RUN_ON_STARTUP`). An Admin can also trigger it with `POST /api/v1/schedules/run-generation`.
- For each active schedule whose `next_due_date` has arrived (in the schedule's time zone), the row is locked with `SELECT … FOR UPDATE SKIP LOCKED`, so concurrent runs or several backend instances never process the same schedule at once.
- If the schedule still has outstanding work, nothing new is generated: the original work order stays visible as overdue (business rule BR-011).
- Otherwise one work order is created for the latest occurrence on or before today, so several missed periods never create a backlog of duplicates. The next due date then moves forward.
- The unique constraint `(schedule_id, scheduled_occurrence_date)` is the final guard against duplicates. Each schedule is processed in its own transaction.
- `RecurrenceCalculator` computes occurrences for DAILY, WEEKLY, MONTHLY (anchored to the start day, so 31 Jan → 28 Feb → 31 Mar) and CUSTOM_DAYS. A schedule whose start date is in the past is not back-filled.
- Retiring an asset pauses its schedules; resuming requires the asset to be ACTIVE and resumes from today.

## 4. Frontend structure

| Folder | Contents |
|---|---|
| `src/app` | `App.tsx` routes and guards (`RequireAuth`, `PublicOnly`, `SignedIn`) |
| `src/components` | `AppLayout` (sidebar, role-filtered navigation), `WorkOrderTable`, `Toast`, shared UI (`ui.tsx`: buttons, cards, modals, badges, empty/loading/error states) |
| `src/features` | `auth` (AuthContext), `assets` (AssetForm, HistoryList), `schedules` (ScheduleForm, ScheduleTable), `workorders` (WorkOrderForm, WorkOrderActions), `inspections` (ChecklistPanel, ChecklistEditor) |
| `src/pages` | Login/Register/Change password, Dashboard, Assets, Asset detail, Schedules, Work orders, Work-order detail, Locations, Users, Audit history, Settings |
| `src/services` | `http.ts` (fetch wrapper, token storage, 401 handling), `api.ts` (typed API functions) |
| `src/hooks`, `src/utils`, `src/types` | TanStack Query hooks, formatting, the client-side permission matrix, API types |

Routes: `/login`, `/register`, `/change-password`, `/` (dashboard), `/my-work` (Technicians), `/work-orders`, `/work-orders/:id`, `/assets`, `/assets/:id`, `/schedules` (Admin, Manager, Viewer), `/locations` (Admin, Manager), `/users` (Admin), `/audit` (Admin), `/settings`.

The UI hides actions the user cannot take (using the role matrix and the `allowedActions` list returned with each work order), but **every rule is enforced again on the server**. The access token is kept in `localStorage` and sent as a bearer header.

## 5. Data architecture

PostgreSQL 16, schema created by Flyway migration `V1__core_schema.sql`. 13 tables, all with UUID primary keys (work orders also have a human-readable number from a sequence starting at 1000, shown as `WO-1000`).

```mermaid
erDiagram
  ORGANISATIONS ||--o{ LOCATIONS : owns
  ORGANISATIONS ||--o{ USERS : employs
  USERS ||--o{ USER_LOCATIONS : "has access"
  LOCATIONS ||--o{ USER_LOCATIONS : "grants access"
  LOCATIONS ||--o{ ASSETS : contains
  ASSETS ||--o{ MAINTENANCE_SCHEDULES : "planned by"
  ASSETS ||--o{ WORK_ORDERS : receives
  MAINTENANCE_SCHEDULES ||--o{ WORK_ORDERS : generates
  WORK_ORDERS ||--o{ WORK_ORDERS : "repair raised from"
  USERS ||--o{ WORK_ORDERS : "assigned to"
  WORK_ORDERS ||--o{ WORK_ORDER_NOTES : has
  WORK_ORDERS ||--o{ WORK_ORDER_SUBMISSIONS : has
  WORK_ORDERS ||--o{ INSPECTION_CHECKLIST_ITEMS : contains
  INSPECTION_CHECKLIST_ITEMS ||--o| INSPECTION_RESULTS : "result of"
  WORK_ORDERS ||--o{ WORK_ORDER_REVIEWS : "reviewed in"
  ORGANISATIONS ||--o{ AUDIT_LOGS : records
```

Integrity rules enforced by the database itself:

- **Tenant isolation:** child tables carry `organisation_id`, and foreign keys are composite `(organisation_id, parent_id)` referencing a `UNIQUE (organisation_id, id)` on the parent, so a row can never point at another organisation's data.
- **Uniqueness:** asset code per organisation, location name per organisation, user email (case-insensitive, across the platform), work-order number, one result per checklist item, one work order per schedule occurrence.
- **CHECK constraints** on every status, role, type, priority, frequency and result column; `interval_value` between 1 and 3650; scheduled work must have a schedule and occurrence date while manual work must not; RETURNED and REOPENED reviews must have comments.
- **Append-only audit:** trigger `trg_audit_logs_immutable` raises an exception on any UPDATE or DELETE of `audit_logs`.
- **Indexes** on `organisation_id`, location, asset, `(assigned_to, status)`, `(due_date, status)`, `(status, next_due_date)` and the audit time lines.

## 6. MCP integration

```mermaid
sequenceDiagram
  participant U as User
  participant C as Claude (MCP client)
  participant A as AssetProof /mcp
  participant S as Service layer
  participant D as PostgreSQL
  U->>C: "Show overdue work at Main Campus"
  C->>A: initialize / tools/list (Bearer MCP token)
  A-->>C: 23 tool definitions with JSON Schemas
  C->>A: tools/call list_overdue_work {locationId}
  A->>A: Verify token type "mcp", version, user active
  A->>S: Same service method as REST, as this user
  S->>D: Org- and location-scoped query (one transaction)
  D-->>S: Rows
  S-->>A: Result DTOs
  A-->>C: content[0].text + structuredContent
  C-->>U: Answer in natural language
  Note over A,D: Writes are audited with channel = MCP
```

- `McpController` implements JSON-RPC 2.0 over the MCP Streamable HTTP transport with plain JSON responses (stateless; `GET /mcp` returns 405). Methods: `initialize`, `notifications/initialized`, `ping`, `tools/list`, `tools/call`.
- `McpToolRegistry` defines 23 tools, each with a JSON Schema built by `JsonSchema`, and maps each call to the **same service methods** used by the REST controllers. There is no separate business logic for Claude.
- The caller's identity comes only from the bearer token. Organisation and user IDs are never accepted as tool arguments.
- Each tool call runs in one transaction. Writes are audited with channel `MCP`, and the web UI shows them as "via Claude".
- Business errors are returned as tool results with `isError: true` and an error code, so Claude can explain or correct them.
- MCP tokens are issued from Settings → Connect Claude (`POST /auth/mcp-token`), last 90 days by default, work only on `/mcp`, and can be revoked at once.

## 7. Security architecture

| Control | Implementation |
|---|---|
| Password storage | BCrypt, strength 12 |
| Password policy | 8–72 characters, at least one letter and one number |
| Temporary passwords | Created by an Admin, shown once, must be changed at first sign-in (all other endpoints return 403 until then) |
| Brute-force protection | 5 failed sign-ins lock that email for 15 minutes (in memory, per backend instance) |
| Tokens | HMAC-signed JWT, issuer `assetproof`, `typ` access or mcp, version claim for revocation |
| Secret | `JWT_SECRET` from the environment or a local `.env` (never committed); at least 32 bytes base64. Without it the backend generates a random key per start and logs a warning |
| Authorisation | Role checks and location checks in the service layer; other organisations' records return 404 |
| Input validation | Bean Validation on request records, enum parsing, date checks, ownership checks, state-machine checks |
| SQL injection | JPA, Criteria Specifications and named parameters only |
| XSS | React escaping; CSP header in the nginx configuration |
| Errors | No stack traces or messages from exceptions in responses (`server.error.include-*: never`) |
| Audit | Append-only, with actor, channel, entity and change summary |

## 8. Configuration

All environment-specific values come from environment variables, optionally read from a `.env` file (support added by the local-run fixes of 12 December 2026).

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/assetproof` | JDBC URL |
| `DB_USERNAME`, `DB_PASSWORD` | local development defaults | Database credentials (set real values outside development) |
| `JWT_SECRET` | none (random per start, with a warning) | Token signing key; required in any shared environment |
| `JWT_ACCESS_TOKEN_MINUTES` | 720 | Web session lifetime |
| `JWT_MCP_TOKEN_DAYS` | 90 | Claude connection token lifetime |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Browser origins allowed to call the API |
| `SCHEDULER_ENABLED`, `SCHEDULER_CRON`, `SCHEDULER_RUN_ON_STARTUP` | `true`, `0 */15 * * * *`, `true` | Automatic generation |
| `PORT` | 8080 | Backend port |
| `VITE_API_BASE_URL` | empty | Frontend build only, when the API is on another origin |

## 9. Deployment views

| Option | How | Status |
|---|---|---|
| Local, separate processes | PostgreSQL + `mvn spring-boot:run` + `npm run dev` | Verified on 12 December 2026 |
| Local, Docker Compose | `docker compose up --build` (db, backend, frontend on 8081) | Files present; the image build was **not verified** in the cloud test environment |
| Cloud | Two containers plus managed PostgreSQL behind HTTPS (see `docs/DEPLOYMENT.md`) | Not deployed; no hosting provider chosen |

## 10. Quality attributes and known limits

- **Scalability:** stateless backend; correctness with several instances is protected by row locks and unique constraints. Login throttling is in memory, so several instances would each count separately.
- **Performance:** all lists are paged (maximum 100), indexes follow the SRS; no load test has been run.
- **Availability:** health endpoint and container health checks exist; the availability target depends on hosting.
- **Not implemented (deferred by the SRS):** email or SMS notifications, attachments and photos, QR codes, PDF reports, vendor portal, cost tracking, spare parts, IoT, OAuth for MCP clients that require it.
