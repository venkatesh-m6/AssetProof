# Changelog

## 1.0.1 — Local run recovery (2026-12-12)
- `pom.xml`: pinned Lombok 1.18.48 (1.18.34 from Spring Boot 3.3.5 crashes javac on JDK 24/25) and Testcontainers
  1.21.4 (1.19.8 uses Docker API 1.32, rejected by Docker Engine 29 / current Docker Desktop).
- Added `.env.example`; the backend now also reads an optional `.env` (project root or `backend/`) via
  `spring.config.import`, so `JWT_SECRET` survives restarts and works from VS Code. Environment variables still win.
- Excluded Spring Boot's `UserDetailsServiceAutoConfiguration` (JWT-only auth; removes the "generated security
  password" startup warning).
- Integration tests: one shared PostgreSQL Testcontainer for all classes (the per-class lifecycle stopped it under
  Spring's cached context, failing `McpIT`).
- Playwright spec: wait for sign-in / password change / dialogs to finish, and scope dialog fields to the dialog.

## 1.0.0 — MVP implementation (2026-12-11)

### Decisions on SRS 21 open technical choices (agreed with the product owner)
- **Authentication transport:** stateless JWT Bearer tokens for both the web app and MCP. Web tokens last 12 hours;
  MCP tokens 90 days. Logout, password changes, deactivation and role changes revoke tokens through per-user token
  versions; MCP tokens can be revoked separately.
- **Invitation delivery:** Admin creates the user with a temporary password (generated or chosen); the user must change
  it at first sign-in. No email delivery in the MVP (SRS 2.2).
- **MCP transport and SDK:** a remote MCP server on the Streamable HTTP transport at `/mcp`, implemented directly as a
  JSON-RPC endpoint in the Spring Boot app (stateless JSON responses). This avoids coupling the MVP to an SDK's release
  cycle and keeps tools calling the same services as REST. Supports protocol versions 2024-11-05 to 2025-11-25.
- **Scheduler execution:** Spring `@Scheduled` cron (default every 15 minutes, configurable) plus a run at startup and
  an Admin "Generate due work now" action. Per-schedule transactions with `FOR UPDATE SKIP LOCKED` and a unique
  occurrence constraint make it retry-safe and multi-instance-safe.
- **Hosting and backups:** container images and compose file provided; provider left to the deployer (docs/DEPLOYMENT.md).

### Interpretations of the SRS (documented, not new requirements)
- Overdue = status OPEN/ASSIGNED/IN_PROGRESS/ON_HOLD and due date before today in the organisation time zone.
  SUBMITTED work is awaiting review, so it is not counted as overdue.
- Missed occurrences (BR-011): while a schedule's work order is outstanding, no new work is generated; when it is
  resolved, the latest due occurrence is generated once (no backlog of duplicates).
- Retirement pauses schedules; reactivation does not resume them automatically, so the manager decides when
  scheduled work restarts (FR-022 "can be scheduled again").
- Deactivated assets accept no new work and generate none; history is kept.
- A FAIL result requires a note so the failure is explained in the history.
- Asset history is built from the append-only audit trail so it can never be edited.
- Technicians see asset history only for work assigned to them (SRS 3.5 "Assigned work").

### Schema additions beyond SRS 9.1
See docs/DATABASE_DESIGN.md. All are required by other SRS requirements (notes, submissions history, repair link,
manual/scheduled distinction, password change, token revocation, MCP audit channel).
