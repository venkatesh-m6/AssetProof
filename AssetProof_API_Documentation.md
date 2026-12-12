# AssetProof – API Documentation

Version 1.0.0 · Prepared December 2026 · Verified against the controllers in `backend/src/main/java/com/assetproof/**/*Controller.java`, the DTO records they use, `SecurityConfig.java` and the running application.

This document covers the two programmatic interfaces of AssetProof:

1. the **REST API** under `/api/v1`, used by the React web application, and
2. the **MCP endpoint** at `/mcp`, used by Claude and other Model Context Protocol clients.

No passwords, secrets or real tokens appear in this document. Values such as `<access token>` are placeholders.

---

## 1. Conventions

### 1.1 Base URL

| Environment | REST base URL | MCP URL |
|---|---|---|
| Local backend | `http://localhost:8080/api/v1` | `http://localhost:8080/mcp` |
| Through the Vite dev server (proxied) | `http://localhost:5173/api/v1` | `http://localhost:5173/mcp` |
| Docker Compose | `http://localhost:8080/api/v1` | `http://localhost:8080/mcp` |

Interactive OpenAPI documentation (springdoc) is served at `/api/v1/docs`, and the machine-readable specification at `/api/v1/openapi`. Both are public.

### 1.2 Authentication

Every endpoint requires an HTTP header `Authorization: Bearer <access token>`, except:

| Public endpoint | Purpose |
|---|---|
| `POST /api/v1/auth/register` | Register an organisation and its first Admin |
| `POST /api/v1/auth/login` | Sign in |
| `GET /api/v1/health` | Health check |
| `/api/v1/docs/**`, `/api/v1/openapi/**` | API documentation |

Tokens are signed JWTs (HMAC, library jjwt 0.12.6). There are two token types:

| Type (`typ` claim) | Issued by | Default lifetime | Accepted by |
|---|---|---|---|
| `access` | `/auth/register`, `/auth/login`, `/auth/change-password` | 720 minutes (`JWT_ACCESS_TOKEN_MINUTES`) | REST API and `/mcp` |
| `mcp` | `/auth/mcp-token` | 90 days (`JWT_MCP_TOKEN_DAYS`) | `/mcp` only. The REST API rejects it with 401 |

Each token carries the user ID (`sub`), organisation ID (`org`), a version number (`ver`) and its type (`typ`). Logging out increments the user's token version and so invalidates every web token; revoking MCP tokens increments a separate MCP token version.

While a user still has a temporary password (`mustChangePassword = true`), every endpoint except `GET /auth/me`, `POST /auth/change-password` and `POST /auth/logout` returns **403 `PASSWORD_CHANGE_REQUIRED`**.

### 1.3 Response envelope

Success:

```json
{ "success": true, "message": "Asset created successfully", "data": { "id": "…", "assetCode": "GEN-001" } }
```

Error:

```json
{ "success": false, "error": { "code": "DUPLICATE_ASSET_CODE", "message": "Asset code already exists", "details": [] } }
```

`details` lists field errors for validation failures (`[{ "field": "name", "message": "must not be blank" }]`). Null fields are omitted from responses. Dates use ISO-8601 (`2026-12-12`), timestamps are UTC instants (`2026-12-12T06:53:10Z`), and IDs are UUIDs.

### 1.4 Paging

List endpoints accept `page` (zero-based, default 0) and `size` (default 20, maximum 100), and return:

```json
{ "items": [ … ], "page": 0, "size": 20, "totalItems": 57, "totalPages": 3 }
```

### 1.5 Status codes

| Status | Meaning | Typical error codes |
|---|---|---|
| 200 / 201 / 204 | Success / created / success without body | |
| 400 | Malformed request or field validation failed | `VALIDATION_ERROR`, `BAD_REQUEST` |
| 401 | Not signed in, or token invalid, expired, revoked or of the wrong type | `UNAUTHENTICATED` |
| 403 | Signed in but not permitted | `FORBIDDEN`, `PASSWORD_CHANGE_REQUIRED` |
| 404 | Not found, **or it belongs to another organisation** | `NOT_FOUND` |
| 409 | Duplicate or conflict | `CONFLICT`, `EMAIL_IN_USE`, `DUPLICATE_ASSET_CODE` |
| 422 | Business rule or state transition not allowed | `VALIDATION_ERROR`, `INVALID_STATE_TRANSITION` |
| 429 | Too many failed sign-ins (5 failures lock the email for 15 minutes) | `TOO_MANY_ATTEMPTS` |
| 500 | Unexpected error; no stack trace or internals are returned | `INTERNAL_ERROR` |

### 1.6 Roles used in this document

| Abbreviation | Role |
|---|---|
| **A** | Admin (whole organisation) |
| **M** | Facility Manager (only at assigned locations) |
| **T** | Technician (only work assigned to them, at assigned locations) |
| **V** | Viewer (read only, at assigned locations) |
| **All** | Any signed-in user, limited to what they may see |

---

## 2. Health

| Method | Endpoint | Auth | Purpose | Response `data` |
|---|---|---|---|---|
| GET | `/health` | Public | Liveness check | `{ "time", "status": "UP", "service": "assetproof" }` |

---

## 3. Authentication (`/auth`)

| Method | Endpoint | Auth | Request body | Response `data` |
|---|---|---|---|---|
| POST | `/auth/register` | Public | `{ organisationName, adminName, adminEmail, password, country, timezone }` | `{ token, expiresAt, user }` (201) |
| POST | `/auth/login` | Public | `{ email, password }` | `{ token, expiresAt, user }` |
| POST | `/auth/logout` | All | none | 204; all of the caller's web tokens are revoked |
| GET | `/auth/me` | All | none | Current user view (below) |
| POST | `/auth/change-password` | All | `{ currentPassword, newPassword }` | `{ token, expiresAt, user }` (a new token) |
| POST | `/auth/mcp-token` | All | none | `{ token, expiresAt, endpointPath: "/mcp" }` |
| POST | `/auth/mcp-token/revoke` | All | none | 204; all of the caller's MCP tokens are revoked |

**Current user view** (`user`): `id, organisationId, organisationName, organisationTimezone, fullName, email, role, mustChangePassword, locationIds[]`.

**Validation:** `organisationName` and `adminName` are required (max 150 characters); emails must be valid and are unique across the platform (case-insensitive); passwords must be 8–72 characters and contain at least one letter and one number (`PasswordPolicy`). Passwords are stored as BCrypt hashes (strength 12).

Example:

```bash
curl -s http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"admin@example.org","password":"<your password>"}'
```

---

## 4. Organisation (`/organisation`)

| Method | Endpoint | Roles | Request body | Response `data` |
|---|---|---|---|---|
| GET | `/organisation` | All | none | `{ id, name, country, timezone, status, createdAt }` |
| PUT | `/organisation` | A | `{ name, country, timezone }` | Updated organisation |

The organisation time zone (an IANA name such as `Asia/Kolkata`) decides what "today" means for due and overdue work.

---

## 5. Locations (`/locations`)

| Method | Endpoint | Roles | Request body / query | Response `data` |
|---|---|---|---|---|
| POST | `/locations` | A | `{ name, address?, city?, region?, country, timezone? }` | Location (201) |
| GET | `/locations` | All | none | Permitted locations (list) |
| GET | `/locations/{id}` | All (permitted) | none | Location |
| PUT | `/locations/{id}` | A, M (assigned) | `{ name, address?, city?, region?, country, timezone?, status? }` | Location. Only an Admin may change `status` |

**Location:** `id, name, address, city, region, country, timezone, status (ACTIVE | DEACTIVATED), createdAt, updatedAt`. Location names are unique within an organisation.

---

## 6. Users (`/users`)

| Method | Endpoint | Roles | Request body / query | Response `data` |
|---|---|---|---|---|
| POST | `/users` | A | `{ fullName, email, role, temporaryPassword?, locationIds[] }` | `{ user, temporaryPassword }` (201) |
| GET | `/users` | A | `?role&status&search&page&size` | Page of users |
| GET | `/users/technicians` | A, M (for that location) | `?locationId=` | Active technicians authorised for the location |
| GET | `/users/{id}` | A | none | User |
| PUT | `/users/{id}` | A | `{ fullName, role }` | User |
| PATCH | `/users/{id}/status` | A | `{ status: ACTIVE \| DEACTIVATED }` | User. An Admin cannot deactivate themselves or the last Admin |
| PUT | `/users/{id}/locations` | A | `{ locationIds[] }` | User |
| POST | `/users/{id}/reset-password` | A | `{ temporaryPassword? }` | `{ user, temporaryPassword }` |

**User:** `id, fullName, email, role (ADMIN | MANAGER | TECHNICIAN | VIEWER), status (ACTIVE | INVITED | DEACTIVATED), mustChangePassword, locationIds[], lastLoginAt, createdAt`. The password hash is never returned.

If `temporaryPassword` is omitted, the server generates one and returns it **once** in the response. The user must change it at first sign-in.

---

## 7. Assets (`/assets`)

| Method | Endpoint | Roles | Request body / query | Response `data` |
|---|---|---|---|---|
| POST | `/assets` | A, M (location) | Asset request (below) | Asset (201) |
| GET | `/assets` | All | `?locationId&category&status&search&page&size` | Page of assets |
| GET | `/assets/categories` | All | none | Distinct category names used in the organisation |
| GET | `/assets/{id}` | All (permitted) | none | Asset |
| PUT | `/assets/{id}` | A, M | Asset request | Asset. Moving an asset to another location also moves its outstanding work |
| PATCH | `/assets/{id}/status` | A, M | `{ status: ACTIVE \| DEACTIVATED \| RETIRED, reason? }` | Asset. `RETIRED` pauses the asset's schedules |
| GET | `/assets/{id}/history` | All (permitted; Technicians see only their own work) | `?page&size` | Page of history entries, newest first |

**Asset request:** `{ locationId, assetCode, name, category, manufacturer?, model?, serialNumber?, installationDate?, purchaseDate?, warrantyEndDate?, supplier?, description? }`. `assetCode` is unique within the organisation (409 `DUPLICATE_ASSET_CODE`).

**Asset:** `id, locationId, locationName, assetCode, name, category, manufacturer, model, serialNumber, installationDate, purchaseDate, warrantyEndDate, supplier, description, status, createdAt, updatedAt`.

**History entry:** built from the append-only audit log; each entry has the action (for example `WORK_ORDER_GENERATED`, `INSPECTION_SUBMITTED`, `WORK_ORDER_APPROVED`, `WORK_ORDER_REOPENED`, `ASSET_STATUS_CHANGED`), the actor, the channel (`WEB`, `MCP` or `SYSTEM`), a change summary and a timestamp.

---

## 8. Maintenance schedules (`/schedules`)

| Method | Endpoint | Roles | Request body / query | Response `data` |
|---|---|---|---|---|
| POST | `/schedules` | A, M | Schedule request (below) | Schedule (201) |
| GET | `/schedules` | A, M, V | `?assetId&locationId&status&page&size` | Page of schedules |
| GET | `/schedules/{id}` | A, M, V | none | Schedule |
| PUT | `/schedules/{id}` | A, M | Schedule request | Schedule. Changing the recurrence recalculates `nextDueDate` |
| POST | `/schedules/{id}/pause` | A, M | none | Schedule (`PAUSED`) |
| POST | `/schedules/{id}/resume` | A, M | none | Schedule (`ACTIVE`). The asset must be ACTIVE; the schedule resumes from today |
| POST | `/schedules/run-generation` | A | none | `{ schedulesChecked, workOrdersCreated, skippedOutstanding, skippedOther, failures }`. Safe to repeat |

**Schedule request:**

```json
{
  "assetId": "…",
  "name": "Monthly generator service",
  "description": "Check oil, coolant and battery",
  "workType": "PREVENTIVE_MAINTENANCE",
  "priority": "HIGH",
  "frequencyType": "MONTHLY",
  "intervalValue": 1,
  "startDate": "2026-12-12",
  "checklistItems": [ { "description": "Oil level", "required": true } ],
  "defaultAssigneeId": "…"
}
```

| Field | Values |
|---|---|
| `workType` | `PREVENTIVE_MAINTENANCE` or `INSPECTION` (inspection schedules need checklist items) |
| `priority` | `LOW`, `MEDIUM` (default), `HIGH`, `CRITICAL` |
| `frequencyType` | `DAILY` (every N days), `WEEKLY` (every N weeks), `MONTHLY` (every N months), `CUSTOM_DAYS` (every N days) |
| `intervalValue` | 1 to 3650 (default 1) |

**Schedule:** `id, assetId, assetCode, assetName, locationId, locationName, name, description, workType, priority, frequencyType, intervalValue, startDate, nextDueDate, timezone, checklistItems[], defaultAssignee…, status (ACTIVE | PAUSED), pauseReason…`.

---

## 9. Work orders (`/work-orders`)

| Method | Endpoint | Roles | Request body / query | Response `data` |
|---|---|---|---|---|
| POST | `/work-orders` | A, M | `{ assetId, workType, title, description?, priority, dueDate, assignedTo?, checklistItems? }` | Work order (201) |
| GET | `/work-orders` | All (Technicians: own work) | `?status (repeatable)&locationId&assetId&assignedTo&workType&priority&source&overdue&dueFrom&dueTo&search&sort (newest \| updated)&page&size` | Page of work orders |
| GET | `/work-orders/{id}` | All (permitted) | none | Work-order detail (below) |
| PUT | `/work-orders/{id}` | A, M | `{ title, description?, priority, dueDate }` | Work order |
| POST | `/work-orders/{id}/assign` | A, M | `{ technicianId }` | Work order (`ASSIGNED`) |
| POST | `/work-orders/{id}/start` | Assignee, A, M | none | Work order (`IN_PROGRESS`) |
| POST | `/work-orders/{id}/hold` | Assignee, A, M | `{ reason }` | Work order (`ON_HOLD`) |
| POST | `/work-orders/{id}/notes` | Assignee, A, M | `{ note }` | Note |
| POST | `/work-orders/{id}/checklist-items` | A, M | `{ items: [{ description, required }] }` | Checklist (inspections, before submission) |
| POST | `/work-orders/{id}/submit` | Assignee, A, M | `{ completionNotes, checklistResults? }` | Work order (`SUBMITTED`) |
| POST | `/work-orders/{id}/review` | A, M | `{ decision: APPROVE \| RETURN, comments? }` | Work order (`COMPLETED` or back to `IN_PROGRESS`). `comments` is required for RETURN |
| POST | `/work-orders/{id}/reopen` | A, M | `{ reason }` | Work order (`COMPLETED` → `IN_PROGRESS`) |
| POST | `/work-orders/{id}/cancel` | A, M | `{ reason }` | Work order (`CANCELLED`) |

`workType` is one of `PREVENTIVE_MAINTENANCE`, `INSPECTION`, `REPAIR`, `CORRECTIVE_MAINTENANCE`.

**Work order (list item):** `id, workOrderNumber (shown as WO-1001), title, description, workType, priority, status, overdue, dueDate, source (MANUAL | SCHEDULED), assetId, assetCode, assetName, locationId, locationName, scheduleId, scheduledOccurrenceDate, originWorkOrderId, assignedTo, assignedToName, inspectionOutcome (PASSED | FAILED), …timestamps`.

**Work-order detail** adds: checklist items with results, progress notes, every submission, every review, linked repair work orders, an activity timeline and `allowedActions` (the actions the caller may take now, used by the web UI to show buttons).

### 9.1 Lifecycle

```
OPEN → ASSIGNED → IN_PROGRESS → SUBMITTED → COMPLETED
IN_PROGRESS ⇄ ON_HOLD
SUBMITTED → IN_PROGRESS   (returned by a manager, comment required)
COMPLETED → IN_PROGRESS   (reopened by a manager, reason required)
OPEN | ASSIGNED | IN_PROGRESS | ON_HOLD → CANCELLED
```

Any other transition returns 422 `INVALID_STATE_TRANSITION`. A technician can never close work directly; completion always goes through submission and review.

**Overdue** is calculated, never stored: a work order is overdue when its status is OPEN, ASSIGNED, IN_PROGRESS or ON_HOLD and its due date is before today in the organisation's time zone.

---

## 10. Inspections (`/work-orders/{id}/…`)

| Method | Endpoint | Roles | Request body | Response `data` |
|---|---|---|---|---|
| GET | `/work-orders/{id}/checklist` | All (permitted) | none | Checklist items with recorded results |
| PUT | `/work-orders/{id}/inspection-results` | Assignee, A, M | `{ results: [{ checklistItemId, result: PASS \| FAIL \| NOT_APPLICABLE, notes? }] }` | Updated checklist. A `FAIL` needs notes |
| POST | `/work-orders/{id}/repair-work-order` | A, M | `{ title?, description?, priority?, dueDate?, assignedTo? }` | New `REPAIR` work order (201) with `originWorkOrderId` = the inspection. The inspection must have at least one failure |

Required checklist items must have a result before an inspection can be submitted. An inspection with any `FAIL` is submitted with outcome `FAILED`, and that outcome is kept after approval.

---

## 11. Dashboard (`/dashboard`)

| Method | Endpoint | Roles | Query | Response `data` |
|---|---|---|---|---|
| GET | `/dashboard/summary` | All | `?locationId` | Summary counts (below) |
| GET | `/dashboard/overdue` | All | `?locationId&page&size` | Page of overdue work orders |
| GET | `/dashboard/upcoming` | All | `?locationId&days` | `{ from, to, workOrders[], scheduledOccurrences[] }` (default window 14 days) |
| GET | `/dashboard/pending-review` | All | `?locationId&page&size` | Page of submitted work orders |

**Summary:** `today, upcomingWindowDays, totalActiveAssets, assetsRequiringAttention, openWorkOrders, assignedWorkOrders, inProgressWorkOrders, onHoldWorkOrders, submittedAwaitingReview, overdueWorkOrders, dueToday, upcomingMaintenance, upcomingInspections, completedLast30Days, failedInspectionsLast30Days`. All counts are limited to the caller's organisation, permitted locations and (for Technicians) their own work.

---

## 12. Audit log (`/audit-logs`)

| Method | Endpoint | Roles | Query | Response `data` |
|---|---|---|---|---|
| GET | `/audit-logs` | A | `?entityType&entityId&actorId&action&channel (WEB \| MCP \| SYSTEM)&page&size` | Page of `{ id, action, entityType, entityId, assetId, actorUserId, actorName, channel, changeSummary, createdAt }` |

The `audit_logs` table is append-only: a database trigger rejects every UPDATE and DELETE.

---

## 13. MCP endpoint (`/mcp`)

### 13.1 Protocol

| Item | Value |
|---|---|
| URL | `POST /mcp` (`GET` returns 405; the server is stateless and does not open event streams) |
| Transport | MCP Streamable HTTP, JSON responses |
| Message format | JSON-RPC 2.0 |
| Supported methods | `initialize`, `notifications/initialized` (202), `ping`, `tools/list`, `tools/call` |
| Protocol versions | `2025-11-25`, `2025-06-18`, `2025-03-26`, `2024-11-05` (the client's version is echoed when supported) |
| Server info | `{ name: "assetproof", title: "AssetProof", version: "1.0.0" }` |
| Authentication | `Authorization: Bearer <MCP token>` (from `POST /auth/mcp-token`) or a web access token. Missing or invalid → HTTP 401 with `WWW-Authenticate: Bearer` |

### 13.2 Results and errors

A successful `tools/call` returns `content[0].text` (the JSON result as text) and `structuredContent` (`{ success: true, data }`). Business errors (validation, permission, not found, invalid transition) are returned as tool results with `isError: true` and `structuredContent.error = { code, message }`, so that Claude can read and correct them. Protocol errors use JSON-RPC codes: -32700 parse error, -32600 invalid request, -32601 unknown method, -32602 invalid params or unknown tool, -32603 internal error.

Each tool call runs in **one database transaction** as the authenticated user. Organisation and user IDs are always taken from the token, never from tool arguments.

### 13.3 Tools (23)

| Tool | Purpose | Main arguments | Permission |
|---|---|---|---|
| `create_asset` | Register equipment | `locationId, assetCode, name, category`, optional details | A, M (location) |
| `get_asset` | One asset | `assetId` | Permitted |
| `list_assets` | List assets | `locationId?, category?, status?, search?, page?, size?` | All |
| `update_asset` | Partial update; `status` retires, deactivates or reactivates | `assetId`, fields to change, `status?`, `statusReason?` | A, M |
| `get_asset_history` | Service history, newest first | `assetId, page?, size?` | Permitted |
| `create_maintenance_schedule` | Recurring schedule | `assetId, name, frequencyType, interval?, startDate, workType?, priority?, checklistItems?, defaultAssigneeId?` | A, M |
| `list_schedules` | List schedules | `assetId?, locationId?, status?` | A, M, V |
| `list_due_work` | Work due today or earlier, or within N days | `withinDays? (0–90), locationId?, technicianId?` | Role and location scoped |
| `list_overdue_work` | Overdue work | `locationId?, technicianId?` | Role and location scoped |
| `list_work_orders` | Search work orders | `statuses[]?, assetId?, locationId?, technicianId?, workType?, search?` | Role and location scoped |
| `get_work_order` | Full detail with checklist, notes, reviews, timeline, allowed actions | `workOrderId` | Permitted |
| `list_pending_review` | Submitted work awaiting review | `locationId?` | Role and location scoped |
| `get_dashboard_summary` | Dashboard counts | `locationId?` | Role and location scoped |
| `create_work_order` | Manual work order | `assetId, workType, title, priority, dueDate`, optional `description, assignedTo, checklistItems` | A, M |
| `assign_work_order` | Assign or reassign a technician | `workOrderId, technicianId` | A, M |
| `start_work_order` | Start or resume work | `workOrderId` | Assignee, A, M |
| `update_work_order` | Edit details, add a progress note, or put on hold | `workOrderId`, `title? description? priority? dueDate? progressNote? holdReason?` | Managers; assignee for notes and hold |
| `record_inspection_results` | Record checklist results | `workOrderId, results[]` | Assignee, A, M |
| `submit_work_order` | Submit for review | `workOrderId, completionNotes, checklistResults?` | Assignee, A, M |
| `review_work_order` | Approve or return | `workOrderId, decision, comments?` | A, M |
| `create_repair_work_order` | Repair from a failed inspection | `inspectionWorkOrderId`, optional details | A, M |
| `list_locations` | Permitted locations with IDs | none | All |
| `list_technicians` | Technicians for a location | `locationId` | A, M |

The exact JSON Schema of each tool's input is returned by `tools/list`.

### 13.4 Example

```bash
curl -s http://localhost:8080/mcp \
  -H "Authorization: Bearer $ASSETPROOF_MCP_TOKEN" \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"list_overdue_work","arguments":{}}}'
```

Keep the token in an environment variable or a secrets store. Never paste it into documents, chats or source code.

---

## 14. Verification notes

- Every route in this document was matched against the `@*Mapping` annotations of the 12 controllers (55 REST operations, plus `/mcp`).
- On 12 December 2026 the full smoke test (`scripts/smoke-test.mjs`, 52 checks through the real REST API and MCP endpoint) passed against a locally running copy, and `tools/list` returned the 23 tools listed above.
- Request fields marked `?` are optional. Field-level limits (for example maximum lengths) are enforced by Bean Validation annotations on the request records and are reported as `VALIDATION_ERROR` with `details[]`.
