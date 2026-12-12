# SRS implementation status

Source: `docs/SRS.md` (AssetProof SRS v1.0). Updated 2026-12-11.

**Implementation status**
- **Implemented**: code is complete and reviewed against the SRS.
- **Partial**: some of it is done; the gap is stated.
- **Deferred**: out of MVP scope per the SRS.

**Testing status**
- **Passed**: executed during development and passed.
- **Written**: automated tests exist but have not been run yet, because the build environment had no access to Maven
  Central. Run `mvn verify`, the smoke test and Playwright (docs/TESTING.md).

## Compliance summary

| Group | Items | Implemented | Verified by executed tests |
|---|---|---|---|
| Functional requirements FR-001–FR-022 | 22 | 22 | 7 fully or in part (frontend and database layers) |
| Business rules BR-001–BR-024 | 24 | 24 | 10 at database / logic level |
| MVP acceptance criteria (SRS 19) | 30 | 28, plus 2 partial (#27 hosting, #29 test runs) | 6 |

All 22 functional requirements are implemented. The backend's end-to-end behaviour still has to be confirmed by running
`mvn verify` and the smoke test. Database rules, recurrence, the lifecycle state machine, dashboard queries and the whole
frontend were executed and pass.

## Functional requirements

| ID | Requirement | Implementation status | Files / modules | Testing status |
|---|---|---|---|---|
| FR-001 | Organisation registration (validation, duplicate email, org + Admin, auto sign-in, isolation) | Implemented | `security/AuthService.register`, `AuthController`, `pages/AuthPages.tsx` | Written (`WorkflowIT`, smoke); UI form Passed |
| FR-002 | Authentication: login, logout, protected resources | Implemented (JWT, BCrypt, token-version revocation, login throttling) | `security/*`, `features/auth/AuthContext.tsx` | Written (`WorkflowIT.authenticationRules`, `JwtServiceTest`); frontend guards Passed |
| FR-003 | Location management, manager limited to assigned locations | Implemented | `location/*`, `pages/LocationsPage.tsx` | Written; cross-org FK Passed (DB) |
| FR-004 | User management: create (temporary password), roles, multi-location, deactivation, history kept | Implemented | `user/*`, `pages/UsersPage.tsx` | Written; forced password change UI Passed |
| FR-005 | Asset register: fields, unique code per org, deactivate, retire, reactivate, history kept | Implemented | `asset/AssetService`, `AssetController`, `features/assets/*`, `pages/Asset*` | Duplicate code + cross-org Passed (DB); service Written |
| FR-006 | Maintenance schedules: daily/weekly/monthly/custom, pause/resume, paused when retired | Implemented | `maintenance/ScheduleService`, `RecurrenceCalculator`, `features/schedules/*` | Recurrence Passed (20,000 randomised checks); service Written |
| FR-007 | Automatic work-order generation, no duplicates, overdue stays visible, retired assets skipped | Implemented | `maintenance/WorkOrderGenerationService`, `MaintenanceScheduler` | Unique occurrence constraint Passed (DB); generation Written (`WorkflowIT`) |
| FR-008 | Manual work-order creation, validation, manual vs generated distinguishable | Implemented (`source` column + check constraint) | `workorder/WorkOrderService.create`, `WorkOrderForm.tsx` | Constraint Passed (DB); service Written |
| FR-009 | Technician assignment: active, same org, authorised for location, reassignment audited | Implemented | `WorkOrderService.assign` | Written |
| FR-010 | Work execution: start, notes, checklist, submit; only assigned work; invalid transitions rejected | Implemented | `WorkOrderService.start/hold/addNote/recordResults`, `WorkOrderStatus` | State machine Passed; service Written |
| FR-011 | Inspection checklist PASS/FAIL/N/A, required items cannot be skipped, failures preserved | Implemented | `inspection/*`, `ChecklistPanel.tsx`, `ChecklistEditor.tsx` | Checklist UI rules Passed; backend Written |
| FR-012 | Failed inspection recorded; separate repair work order linked to the inspection | Implemented | `WorkOrderService.createRepair`, `InspectionController` | Written (`WorkflowIT.failedInspection…`) |
| FR-013 | Completion submission: notes required, checklist complete, SUBMITTED, who/when recorded | Implemented (each submission kept) | `WorkOrderService.submit`, `work_order_submissions` | Submit-blocking UI Passed; backend Written |
| FR-014 | Manager review: approve → COMPLETED, return → IN_PROGRESS with reason, reopen preserves history | Implemented | `WorkOrderService.review/reopen`, `WorkOrderActions.tsx` | Return-needs-reason Passed (UI + DB constraint); backend Written |
| FR-015 | Lifecycle statuses and validated transitions | Implemented | `workorder/WorkOrderStatus` | Passed (22 transitions) |
| FR-016 | Dashboard by role and location; overdue derived | Implemented | `dashboard/*`, `pages/DashboardPage.tsx` | SQL Passed on PostgreSQL (all scopes); UI Passed |
| FR-017 | Asset service history (work, inspections, repairs, submissions, reviews, reopening, status, schedules) | Implemented | `asset/AssetHistoryService`, `features/assets/HistoryList.tsx` | UI Passed (render); backend Written |
| FR-018 | Audit logging of all listed events, not editable | Implemented (append-only trigger, channel WEB/MCP/SYSTEM) | `audit/*`, `pages/AuditPage.tsx` | Immutability Passed (DB); recording Written |
| FR-019 | REST API: validation, auth, permissions, rules, structured responses, meaningful codes | Implemented (+ OpenAPI at `/api/v1/docs`) | all controllers, `common/*` | Written |
| FR-020 | Claude MCP integration: 13 required tools (+10 more), user identity, same rules/services/DB | Implemented | `mcp/McpController`, `McpToolRegistry` | Written (`McpIT`, smoke) |
| FR-021 | Web and Claude data consistency | Implemented (one service layer, one database) | `mcp/*`, services | Written (`McpIT.claudeCreatedRecords…`) |
| FR-022 | Asset retirement and reactivation | Implemented | `AssetService.changeStatus`, `ScheduleService.resume` | Written (`WorkflowIT.retiredAsset…`) |

## Business rules

| ID | Rule | Status | Where | Testing |
|---|---|---|---|---|
| BR-001 | Every record belongs to one organisation | Implemented | `organisation_id` on every table, composite FKs | Passed (DB) |
| BR-002 | Multiple locations | Implemented | `locations` | Written |
| BR-003 | Asset in one org and one location | Implemented | composite FK | Passed (DB) |
| BR-004 | Asset code unique per organisation | Implemented | unique constraint + service | Passed (DB) |
| BR-005 | Own organisation only | Implemented | org-scoped queries; 404 for other orgs | Written |
| BR-006 | Managers: assigned locations only | Implemented | `AccessPolicy` | Written |
| BR-007 | Technicians: multiple locations | Implemented | `user_locations` | Written (smoke) |
| BR-008 | Only Admin/Manager manage schedules | Implemented | `ScheduleService` | Written; UI matrix Passed |
| BR-009 | Schedule belongs to one asset | Implemented | FK; asset change rejected | Written |
| BR-010 | No duplicate work per occurrence | Implemented | unique constraint + row lock | Passed (DB) |
| BR-011 | Missed work remains as the original overdue work order | Implemented | generation skips while outstanding | Written |
| BR-012 | Retiring pauses schedules | Implemented | `AssetService.changeStatus` | Written |
| BR-013 | Failed inspections stay failed | Implemented | outcome kept on approval; results audited | Written |
| BR-014 | Separate repair work order | Implemented | `createRepair` | Written |
| BR-015 | Completion requires submission | Implemented | no direct close transition | Passed (state machine) |
| BR-016 | Only Admin/Manager approve | Implemented | `review` | Written |
| BR-017 | Manager may return work | Implemented | `review` RETURN | Passed (UI); Written |
| BR-018 | Only Admin/Manager reopen | Implemented | `reopen` | Written |
| BR-019 | Reopening preserves history | Implemented | reviews/submissions tables, audit | Written |
| BR-020 | Deactivated users keep history references | Implemented | no deletes; FK intact | Written |
| BR-021 | Retired assets keep history | Implemented | no deletes | Written |
| BR-022 | Overdue derived | Implemented | `WorkOrder.isOverdue`, SQL | Passed |
| BR-023 | MCP follows REST rules | Implemented | shared services, one transaction per tool | Written |
| BR-024 | No AI inference calls | Implemented | no AI SDKs or keys anywhere | Passed (dependency review) |

## Non-functional requirements

| Section | Status | Notes |
|---|---|---|
| 6.1 Performance | Implemented | All lists paginated (max 100), indexes per SRS 9.4, batch name lookups. Load test not yet run |
| 6.2 Security | Implemented | HTTPS via deployment, BCrypt(12), no secrets in code/logs, server-side authorisation, org + location isolation, env-var secrets, validation, parameterised queries, CORS allow-list, audited actions |
| 6.3 Reliability | Implemented | Transactional services; per-schedule transactions; retry-safe generation; DB-level duplicate guard; no deletes |
| 6.4 Availability | Partial | Health checks and container images provided; 99% target depends on hosting (not deployed yet) |
| 6.5 Scalability | Implemented | Modular monolith, pagination, indexes, MCP separate from business logic |
| 6.6 Maintainability | Implemented | Module packages, services hold rules, DTOs, Flyway, tests, docs |
| 6.7 Usability | Implemented | Role navigation, loading/empty/error/success states, readable badges, confirmations for destructive actions, responsive (verified 390 px) |
| 6.8 Compatibility | Implemented | Modern browsers; responsive; MCP protocol versions 2024-11-05 to 2025-11-25 |
| 6.9 Data integrity | Implemented, **Passed** | PK/FK, unique codes, status checks, cross-org prevention, transactions |

## UI requirements (SRS 12)

| Page | Status | File |
|---|---|---|
| Registration, Login | Implemented, Passed | `pages/AuthPages.tsx` |
| First-login password change | Implemented, Passed | `pages/AuthPages.tsx` |
| Dashboard (summary, open, due/overdue, approvals, upcoming, location filter) | Implemented, rendered | `pages/DashboardPage.tsx` |
| Asset list (search, filters, add) | Implemented, rendered | `pages/AssetsPage.tsx` |
| Asset details (info, status, schedules, work, history, edit/retire/reactivate) | Implemented, rendered | `pages/AssetDetailPage.tsx` |
| Schedule management (list, asset, frequency, next due, pause/resume) | Implemented | `pages/SchedulesPage.tsx`, `features/schedules/*` |
| Work-order list (number, asset, type, technician, priority, due, status, overdue + review filters) | Implemented | `pages/WorkOrdersPage.tsx` |
| Work-order details (instructions, asset, assignment, notes, checklist, submission, review) | Implemented, rendered | `pages/WorkOrderDetailPage.tsx`, `features/workorders/WorkOrderActions.tsx` |
| User management | Implemented | `pages/UsersPage.tsx` |
| Audit history | Implemented | `pages/AuditPage.tsx` |
| Settings + Connect Claude | Implemented | `pages/SettingsPage.tsx` |
| 12.3 UI states, 12.4 role-adaptive navigation | Implemented, Passed | `components/ui.tsx`, `components/AppLayout.tsx` |

## Security requirements (SRS 13)

| Item | Status |
|---|---|
| 13.1 Spring Security, hashing, token protection, logout, expiry, no hash exposure | Implemented |
| 13.2 RBAC, location checks, org scoping, backend enforcement | Implemented |
| 13.3 Tenant isolation for all entity types | Implemented (Passed at DB level) |
| 13.4 Input validation (required, lengths, dates, IDs, enums, ownership, transitions) | Implemented |
| 13.5 HTTPS, restricted DB credentials, no committed secrets, no token logging, backups, restricted audit | Implemented in code/config; backups depend on hosting |
| 13.6 SQLi, XSS (React escaping, CSP), CSRF (Bearer, no cookies), broken access control, IDOR, credential exposure, request throttling (login), mass assignment (explicit DTOs), configuration | Implemented |

## MVP acceptance criteria (SRS 19)

| # | Criterion | Status |
|---|---|---|
| 1–6 | Registration, Admin login, locations, users and roles, manager location limits, multi-location technicians | Implemented; Written tests |
| 7–8 | Assets; recurrence options | Implemented; recurrence Passed |
| 9–11 | Automatic generation; no duplicates; missed work stays overdue | Implemented; duplicate guard Passed (DB) |
| 12–18 | Assign, perform, submit; inspections P/F/N/A; failures kept; repairs; approve/return; reopen | Implemented; UI rules Passed |
| 19 | Retired assets keep history and stop generation | Implemented |
| 20–22 | Dashboard by permission; history; audit | Implemented; dashboard SQL Passed |
| 23–25 | Claude creates/retrieves real records; visible and editable both ways | Implemented; Written (`McpIT`) |
| 26 | Organisation and location isolation | Implemented; Passed (DB) |
| 27 | Publicly accessible over HTTPS | **Partial**: deployment assets ready; not deployed (provider not chosen) |
| 28 | No AI inference calls or keys | Implemented; Passed |
| 29 | Critical automated tests pass | **Partial**: frontend, DB and logic suites pass; `mvn verify`, smoke and Playwright not yet run |
| 30 | Documentation and deployment instructions | Implemented |

## Deferred (SRS 2.2)

Email/SMS, QR codes, attachments, PDF reports, vendor portals, cost accounting, spare parts, IoT, predictive
maintenance, GPS, native apps, advanced analytics, AI inference, workflow builders.
