# API documentation

Base path: `/api/v1`. All endpoints need `Authorization: Bearer <access token>` except `POST /auth/register`,
`POST /auth/login` and `GET /health`. Interactive OpenAPI docs are served at `/api/v1/docs` (spec: `/api/v1/openapi`).

## Response format (SRS 10.8)

```json
{ "success": true, "message": "Asset created successfully", "data": { "id": "…", "assetCode": "GEN-001" } }
```
```json
{ "success": false, "error": { "code": "DUPLICATE_ASSET_CODE", "message": "Asset code already exists", "details": [] } }
```

| Status | Meaning | Typical codes |
|---|---|---|
| 200 / 201 / 204 | Success / created / no body | |
| 202 | MCP notification accepted | |
| 400 | Malformed request or field validation failed | `VALIDATION_ERROR` (with `details[]`), `BAD_REQUEST` |
| 401 | Not signed in, token invalid, expired or revoked | `UNAUTHENTICATED` |
| 403 | Signed in but not allowed | `FORBIDDEN`, `PASSWORD_CHANGE_REQUIRED` |
| 404 | Not found **or belongs to another organisation** | `NOT_FOUND` |
| 409 | Duplicate / conflict | `CONFLICT`, `EMAIL_IN_USE`, `DUPLICATE_ASSET_CODE` |
| 422 | Business-rule or state-transition failure | `VALIDATION_ERROR`, `INVALID_STATE_TRANSITION` |
| 429 | Too many failed sign-ins | `TOO_MANY_ATTEMPTS` |
| 500 | Unexpected error (no internals exposed) | `INTERNAL_ERROR` |

List endpoints return `{ items, page, size, totalItems, totalPages }`; `page` is zero-based and `size` is capped at 100.

## Authentication

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/auth/register` | Register organisation + initial Admin; returns `{ token, expiresAt, user }` |
| POST | `/auth/login` | `{ email, password }` → `{ token, expiresAt, user }` |
| POST | `/auth/logout` | Revokes all of the caller's web tokens (204) |
| GET | `/auth/me` | Current user, organisation, role, `mustChangePassword`, `locationIds` |
| POST | `/auth/change-password` | `{ currentPassword, newPassword }` → new token; required after a temporary password |
| POST | `/auth/mcp-token` | Issue a Claude (MCP) token: `{ token, expiresAt, endpointPath }` |
| POST | `/auth/mcp-token/revoke` | Revoke all of the caller's MCP tokens |

While `mustChangePassword` is true, every endpoint except `/auth/me`, `/auth/change-password` and `/auth/logout`
returns 403 `PASSWORD_CHANGE_REQUIRED`.

## Organisation, locations, users

| Method | Endpoint | Who | Notes |
|---|---|---|---|
| GET | `/organisation` | all | |
| PUT | `/organisation` | Admin | `{ name, country, timezone }` |
| POST | `/locations` | Admin | `{ name, address?, city?, region?, country, timezone? }` |
| GET | `/locations` | all | permitted locations only |
| GET | `/locations/{id}` | permitted | |
| PUT | `/locations/{id}` | Admin, Manager (assigned) | `status` change Admin only |
| POST | `/users` | Admin | `{ fullName, email, role, temporaryPassword?, locationIds[] }` → `{ user, temporaryPassword }` |
| GET | `/users?role&status&search&page&size` | Admin | |
| GET | `/users/technicians?locationId=` | Admin, Manager (location) | active technicians for assignment |
| GET / PUT | `/users/{id}` | Admin | PUT `{ fullName, role }` |
| PATCH | `/users/{id}/status` | Admin | `{ status: ACTIVE \| DEACTIVATED }`; cannot deactivate self or the last Admin |
| PUT | `/users/{id}/locations` | Admin | `{ locationIds[] }` |
| POST | `/users/{id}/reset-password` | Admin | `{ temporaryPassword? }` → `{ user, temporaryPassword }` |

## Assets

| Method | Endpoint | Who | Notes |
|---|---|---|---|
| POST | `/assets` | Admin, Manager (location) | `{ locationId, assetCode, name, category, manufacturer?, model?, serialNumber?, installationDate?, purchaseDate?, warrantyEndDate?, supplier?, description? }` |
| GET | `/assets?locationId&category&status&search&page&size` | all (permitted locations) | |
| GET | `/assets/categories` | all | |
| GET | `/assets/{id}` | permitted | |
| PUT | `/assets/{id}` | Admin, Manager | moving location also moves outstanding work |
| PATCH | `/assets/{id}/status` | Admin, Manager | `{ status: ACTIVE \| DEACTIVATED \| RETIRED, reason? }`; RETIRED pauses schedules |
| GET | `/assets/{id}/history?page&size` | permitted (Technicians: own work only) | audit-based timeline |

## Maintenance schedules

| Method | Endpoint | Who | Notes |
|---|---|---|---|
| POST | `/schedules` | Admin, Manager | `{ assetId, name, description?, workType (PREVENTIVE_MAINTENANCE \| INSPECTION), priority?, frequencyType (DAILY \| WEEKLY \| MONTHLY \| CUSTOM_DAYS), intervalValue?, startDate, checklistItems?[{description, required}], defaultAssigneeId? }` |
| GET | `/schedules?assetId&locationId&status&page&size` | Admin, Manager, Viewer | |
| GET / PUT | `/schedules/{id}` | | recurrence change recalculates `nextDueDate` |
| POST | `/schedules/{id}/pause` | Admin, Manager | |
| POST | `/schedules/{id}/resume` | Admin, Manager | asset must be ACTIVE; resumes from today |
| POST | `/schedules/run-generation` | Admin | runs generation now for the organisation; safe to repeat |

## Work orders

| Method | Endpoint | Who | Notes |
|---|---|---|---|
| POST | `/work-orders` | Admin, Manager | `{ assetId, workType, title, description?, priority, dueDate, assignedTo?, checklistItems? }` |
| GET | `/work-orders?status&locationId&assetId&assignedTo&workType&priority&source&overdue&dueFrom&dueTo&search&sort&page&size` | all (Technicians: own) | `status` repeatable; `sort`: `newest`, `updated` |
| GET | `/work-orders/{id}` | permitted | detail: checklist, notes, submissions, reviews, repairs, timeline, `allowedActions` |
| PUT | `/work-orders/{id}` | Admin, Manager | `{ title, description?, priority, dueDate }` |
| POST | `/work-orders/{id}/assign` | Admin, Manager | `{ technicianId }` (active, same organisation, authorised for location) |
| POST | `/work-orders/{id}/start` | assignee, Admin, Manager | ASSIGNED or ON_HOLD → IN_PROGRESS |
| POST | `/work-orders/{id}/hold` | assignee, Admin, Manager | `{ reason }` |
| POST | `/work-orders/{id}/notes` | assignee, Admin, Manager | `{ note }` |
| POST | `/work-orders/{id}/checklist-items` | Admin, Manager | `{ items[] }` (inspections, before submission) |
| POST | `/work-orders/{id}/submit` | assignee, Admin, Manager | `{ completionNotes, checklistResults? }` |
| POST | `/work-orders/{id}/review` | Admin, Manager | `{ decision: APPROVE \| RETURN, comments? }` (comments required for RETURN) |
| POST | `/work-orders/{id}/reopen` | Admin, Manager | `{ reason }` COMPLETED → IN_PROGRESS |
| POST | `/work-orders/{id}/cancel` | Admin, Manager | `{ reason }` |

### Inspections

| Method | Endpoint | Notes |
|---|---|---|
| GET | `/work-orders/{id}/checklist` | items with recorded results |
| PUT | `/work-orders/{id}/inspection-results` | `{ results: [{ checklistItemId, result: PASS \| FAIL \| NOT_APPLICABLE, notes? }] }`; FAIL needs notes |
| POST | `/work-orders/{id}/repair-work-order` | `{ title?, description?, priority?, dueDate?, assignedTo? }`; inspection must have a failure |

### Lifecycle (FR-015)

```
OPEN → ASSIGNED → IN_PROGRESS → SUBMITTED → COMPLETED
IN_PROGRESS ⇄ ON_HOLD      SUBMITTED → IN_PROGRESS (returned)      COMPLETED → IN_PROGRESS (reopened)
OPEN | ASSIGNED | IN_PROGRESS | ON_HOLD → CANCELLED
```

**Overdue** is never stored: a work order is overdue when its status is OPEN, ASSIGNED, IN_PROGRESS or ON_HOLD and its
due date is before today in the organisation's time zone. Submitted work is waiting for review and is not overdue.

## Dashboard and audit

| Method | Endpoint | Notes |
|---|---|---|
| GET | `/dashboard/summary?locationId` | counts (see `DashboardService.Summary`) |
| GET | `/dashboard/overdue?locationId&page&size` | |
| GET | `/dashboard/upcoming?locationId&days` | work due in the window + schedule occurrences that will generate work |
| GET | `/dashboard/pending-review?locationId&page&size` | |
| GET | `/audit-logs?entityType&entityId&actorId&action&channel&page&size` | Admin only; `channel`: WEB, MCP, SYSTEM |

---

# MCP endpoint

- **URL:** `POST /mcp`, JSON-RPC 2.0, Streamable HTTP transport with JSON responses (stateless; `GET /mcp` → 405).
- **Auth:** `Authorization: Bearer <MCP token>` (from `/auth/mcp-token`) or a web access token. MCP tokens are rejected
  by the REST API. Missing/invalid token → HTTP 401 with `WWW-Authenticate: Bearer`.
- **Methods:** `initialize`, `notifications/initialized` (202), `ping`, `tools/list`, `tools/call`.
- **Protocol versions:** 2025-11-25, 2025-06-18, 2025-03-26, 2024-11-05 (the client's version is echoed when supported).
- **Results:** `content[0].text` holds the JSON result; `structuredContent` holds `{ success, data }` or
  `{ success: false, error: { code, message } }`. Business errors are tool results with `isError: true`, so Claude can
  read and correct them; protocol errors use JSON-RPC error codes (-32700, -32600, -32601, -32602, -32603).
- Each tool call runs in one database transaction and as the authenticated user. Organisation and user IDs are never
  read from arguments.

| Tool | Purpose | Permission |
|---|---|---|
| `create_asset` | Register equipment | Admin, Manager (location) |
| `get_asset` | Retrieve one asset | permitted |
| `list_assets` | List permitted assets (filters, paging) | all |
| `update_asset` | Partial update; `status` to retire/deactivate/reactivate | Admin, Manager |
| `get_asset_history` | Asset service history | permitted |
| `create_maintenance_schedule` | Create a recurring schedule | Admin, Manager |
| `list_schedules` | List schedules | Admin, Manager, Viewer |
| `list_due_work` | Outstanding work due today or within N days | role/location |
| `list_overdue_work` | Overdue work | role/location |
| `list_work_orders` | Search work orders | role/location |
| `get_work_order` | Full work-order detail | permitted |
| `list_pending_review` | Submitted work awaiting review | role/location |
| `get_dashboard_summary` | Dashboard counts | role/location |
| `create_work_order` | Create a work order | Admin, Manager |
| `assign_work_order` | Assign a technician | Admin, Manager |
| `start_work_order` | Start or resume work | assignee, Admin, Manager |
| `update_work_order` | Edit details, add a progress note, or put on hold | managers / assignee |
| `record_inspection_results` | Record checklist results | assignee, Admin, Manager |
| `submit_work_order` | Submit technician completion | assignee, Admin, Manager |
| `review_work_order` | Approve or return submitted work | Admin, Manager |
| `create_repair_work_order` | Repair from a failed inspection | Admin, Manager |
| `list_locations` | Permitted locations and IDs | all |
| `list_technicians` | Technicians for a location | Admin, Manager |

Example:

```bash
curl -s https://host/mcp -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"list_overdue_work","arguments":{}}}'
```
