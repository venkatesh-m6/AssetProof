# Database design

PostgreSQL 16. The schema is created and versioned by Flyway (`backend/src/main/resources/db/migration`);
Hibernate never changes it (`ddl-auto: none`).

## Tables

| Table | Purpose | Key columns |
|---|---|---|
| `organisations` | Customer accounts | name, country, timezone, status |
| `locations` | Sites of an organisation | organisation_id, name (unique per org), timezone override, status |
| `users` | Logins | organisation_id, email (unique, case-insensitive), password_hash (BCrypt), role, status, must_change_password, token_version, mcp_token_version |
| `user_locations` | Location access for Managers, Technicians, Viewers | (user_id, location_id) PK |
| `assets` | Equipment register | organisation_id, location_id, asset_code (unique per org), status ACTIVE/DEACTIVATED/RETIRED, supplier and date fields |
| `maintenance_schedules` | Recurring rules | asset_id, work_type, priority, frequency_type, interval_value, start_date, next_due_date, timezone, checklist_template (jsonb), default_assignee, status ACTIVE/PAUSED, pause_reason |
| `work_orders` | Individual jobs | work_order_number (sequence), asset_id, location_id, schedule_id, scheduled_occurrence_date, origin_work_order_id, source MANUAL/SCHEDULED, work_type, priority, due_date, assigned_to, status, inspection_outcome, completion and timestamps, reopen_count |
| `work_order_notes` | Progress notes | work_order_id, author_id, note |
| `work_order_submissions` | Every technician submission (kept across returns) | completion_notes, inspection_outcome, submitted_by/at |
| `inspection_checklist_items` | Checklist lines of an inspection | work_order_id, description, is_required, sort_order |
| `inspection_results` | Result per checklist item | result PASS/FAIL/NOT_APPLICABLE, notes, recorded_by/at |
| `work_order_reviews` | Review decisions | decision APPROVED/RETURNED/REOPENED, comments (required unless APPROVED) |
| `audit_logs` | Append-only audit trail | actor_user_id, action, entity_type, entity_id, asset_id, channel WEB/MCP/SYSTEM, change_summary (jsonb) |

Additions beyond SRS 9.1 (needed by other SRS requirements): `assets.supplier` (FR-005), schedule `description`,
`timezone`, `work_type`, `priority`, `checklist_template`, `default_assignee` (FR-006, FR-011),
`work_orders.work_order_number`, `source`, `origin_work_order_id`, `inspection_outcome`, `completion_notes`,
`submitted_by`, `cancelled_at`, `reopen_count` (FR-008, FR-012–FR-014), `work_order_notes` and
`work_order_submissions` (FR-010, FR-013, BR-019), `audit_logs.asset_id` and `channel` (FR-017, FR-018),
`users.must_change_password`, `token_version`, `mcp_token_version` (temporary passwords, logout, revocation).

## Relationships

```mermaid
erDiagram
    ORGANISATIONS ||--o{ LOCATIONS : owns
    ORGANISATIONS ||--o{ USERS : contains
    USERS ||--o{ USER_LOCATIONS : assigned
    LOCATIONS ||--o{ USER_LOCATIONS : permits
    LOCATIONS ||--o{ ASSETS : contains
    ASSETS ||--o{ MAINTENANCE_SCHEDULES : has
    ASSETS ||--o{ WORK_ORDERS : receives
    MAINTENANCE_SCHEDULES ||--o{ WORK_ORDERS : generates
    WORK_ORDERS ||--o{ WORK_ORDERS : "repair raised from"
    WORK_ORDERS ||--o{ WORK_ORDER_NOTES : has
    WORK_ORDERS ||--o{ WORK_ORDER_SUBMISSIONS : has
    WORK_ORDERS ||--o{ INSPECTION_CHECKLIST_ITEMS : contains
    INSPECTION_CHECKLIST_ITEMS ||--o| INSPECTION_RESULTS : records
    WORK_ORDERS ||--o{ WORK_ORDER_REVIEWS : reviewed
    ORGANISATIONS ||--o{ AUDIT_LOGS : records
```

## Integrity rules enforced by the database

- **No cross-organisation links.** Every child table carries `organisation_id`, and foreign keys are composite
  `(organisation_id, parent_id)` referencing a `UNIQUE (organisation_id, id)` on the parent. An asset cannot point at
  another organisation's location, a work order at another organisation's asset, and so on (SRS 6.9, 9.3).
- **No duplicate scheduled work:** `UNIQUE (schedule_id, scheduled_occurrence_date)` on `work_orders` (BR-010).
- **Scheduled vs manual:** a check constraint requires schedule and occurrence for `SCHEDULED` work and forbids an
  occurrence date on `MANUAL` work (FR-008 "distinguishable").
- **Unique asset codes per organisation**, unique location names per organisation, unique emails (case-insensitive).
- **Valid status and enum values** via `CHECK` constraints on every status, role, type and priority column.
- **Returned/reopened reviews need comments** (check constraint).
- **Audit log is append-only:** a trigger rejects `UPDATE` and `DELETE` on `audit_logs` (FR-018).
- **No physical deletes** of business records anywhere in the application (BR-020, BR-021).

## Indexes (SRS 9.4)

`organisation_id` on every tenant table; `location_id` on assets and work orders; `asset_id` on schedules and work
orders; `(assigned_to, status)` and `(due_date, status)` on work orders; `(status, next_due_date)` on schedules;
`lower(email)` unique on users; `(organisation_id, asset_code)` unique on assets; `(schedule_id,
scheduled_occurrence_date)` unique on work orders; `(organisation_id, created_at)`, `(asset_id, created_at)` and
`(entity_type, entity_id)` on audit logs; foreign-key indexes on notes, submissions, checklist items and reviews.

## Scheduler concurrency

Each due schedule is processed in its own transaction after `SELECT … FOR UPDATE SKIP LOCKED`, so concurrent runs or
several backend instances never handle the same schedule at the same time; the unique occurrence constraint is the
final safeguard.
