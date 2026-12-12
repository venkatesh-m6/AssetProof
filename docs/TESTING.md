# Testing

## Results recorded during development

The build environment had Java 21, Node 22 and PostgreSQL 16, but **no access to Maven Central**, so Spring Boot
dependencies could not be downloaded. Everything that did not need them was executed; the Maven suites are written and
must be run on a machine with Maven Central (see "Run locally" below).

| Suite | What it covers | Command | Result |
|---|---|---|---|
| Database migration | `V1__core_schema.sql` applies cleanly to PostgreSQL 16 | `psql -f V1__core_schema.sql` | **Passed** |
| Database constraints | 11 negative cases: duplicate asset code, cross-organisation asset/location/user/work-order links, case-insensitive duplicate email, invalid status/priority, duplicate scheduled occurrence, return without reason, audit UPDATE and DELETE | `backend/src/test/sql/schema_constraints_test.sql` | **11/11 passed** |
| Dashboard SQL | All 16 native dashboard queries executed against seeded data for Admin (org-wide), location-scoped and Technician scopes; counts matched expectations (e.g. attention = overdue asset + failed inspection without repair) | ad-hoc harness | **Passed** |
| Recurrence engine | Daily/weekly/monthly/custom, month-end anchoring (Jan 31 → Feb 28 → Mar 31), leap years, before-start, plus 20,000 randomised cross-checks against brute-force enumeration | `javac` + harness (same cases as `RecurrenceCalculatorTest`) | **Passed** |
| Work-order state machine | 12 allowed and 10 forbidden transitions | `javac` + harness (same cases as `WorkOrderStatusTest`) | **Passed** |
| Backend static checks | Every Java file checked for missing/unused imports | script | **Passed** |
| Frontend type check | `tsc --noEmit` in strict mode | `npm run typecheck` | **Passed** |
| Frontend unit + component tests | permission matrix, formatting, query building, routing guards, sign-in, sign-in error, forced password change, password validation, role-based navigation, checklist rules and panel, work-order action bar (allowed actions, return needs reason, submit blocked by checklist) | `npm test` | **21/21 passed** |
| Frontend production build | Vite build | `npm run build` | **Passed** (309 kB JS, 93 kB gzipped) |
| Visual check | Login, dashboard, asset list, asset detail, work-order detail (desktop 1360 px) and dashboard (390 px phone) rendered in headless Chrome against fixture data; no console errors | Playwright + Chrome | **Passed**. Fixed: modal focus bug, cramped compact tables |
| Smoke script | Full workflow, permissions, tenant isolation, MCP against a running backend | `node scripts/smoke-test.mjs` | **52/52 passed** (2026-12-12) |
| Playwright E2E | Critical workflow (desktop) and phone login | `npm run e2e` | **3 passed, 1 skipped by design** (2026-12-12) after fixing test-script races and ambiguous locators |
| Backend unit tests | `RecurrenceCalculatorTest`, `WorkOrderStatusTest`, `PasswordPolicyTest`, `JwtServiceTest` | `mvn test` | **35/35 passed** on JDK 21 and JDK 25 (2026-12-12) |
| Backend integration tests | `WorkflowIT` (6 scenarios), `McpIT` (4 scenarios) on real PostgreSQL via Testcontainers | `mvn verify` | **10/10 passed** (2026-12-12) after pinning Testcontainers 1.21.4 and sharing one container across test classes |

Bugs found and fixed by these runs: the modal dialog re-focused its first field on every keystroke (caught by the
review-dialog component test); compact dashboard tables were cut off at half width (caught by screenshots); nullable
UUID filters written as `(:param is null or …)` would fail on PostgreSQL and were rewritten as criteria
Specifications (code review).

## Run locally (in this order)

```bash
# 1. Backend: compile, unit tests, then integration tests (Docker must be running for Testcontainers)
cd backend
mvn -B verify

# 2. Database constraint tests on a fresh, migrated database
createdb assetproof_test
psql -d assetproof_test -f src/main/resources/db/migration/V1__core_schema.sql
psql -d assetproof_test -v ON_ERROR_STOP=1 -f src/test/sql/schema_constraints_test.sql   # expect 11 "PASS" notices

# 3. Frontend
cd ../frontend
npm ci && npm run typecheck && npm test && npm run build

# 4. Whole stack: start backend + frontend (README), then
node ../scripts/smoke-test.mjs                         # 52 API + MCP checks
npx playwright install chromium && npm run e2e         # browser workflow (E2E_BASE_URL defaults to :5173)
```

## Coverage of SRS 14

| SRS section | Where |
|---|---|
| 14.1 Unit: asset validation, permissions, schedule dates, duplicate prevention, transitions, inspection validation, approval/reopening | `RecurrenceCalculatorTest`, `WorkOrderStatusTest`, `PasswordPolicyTest`, `JwtServiceTest`, `WorkflowIT` |
| 14.2 Integration: repositories, FKs, transactions, auth, isolation, scheduler + DB | `WorkflowIT`, `McpIT`, `schema_constraints_test.sql` |
| 14.3 API: valid/invalid/missing fields, 401/403, duplicates, invalid transitions, cross-org | `WorkflowIT`, `smoke-test.mjs` |
| 14.4 Frontend: forms, navigation, validation, role UI, loading/error, work-order actions | Vitest suites |
| 14.5 E2E: 13-step critical scenario + additional scenarios | `e2e/critical-workflow.spec.ts`, `smoke-test.mjs`, `WorkflowIT` |
| 14.6 MCP: discovery, inputs, identity, role/location, persistence, dashboard visibility, audit, no inference | `McpIT`, `smoke-test.mjs` (no AI SDK or keys exist in `pom.xml`/`package.json`) |
| 14.7 Performance: paginated lists, duplicate prevention under repeated runs | `WorkflowIT.outstandingOverdueWorkIsNotDuplicated`; load testing not yet done |
| 14.8 Security: auth, RBAC, tenant/location isolation, validation, secrets | `WorkflowIT.authenticationRules`, `organisationAndLocationIsolation`, `McpIT` |
