# Implementation plan

Status values follow SRS 17: **Completed** only when verified. "Implemented" means the code is written and reviewed
but its verification (the Maven build and tests) has not yet been run, because the build environment could not reach
Maven Central.

| Phase | Tasks | Status | Verification |
|---|---|---|---|
| 1. Project initialisation | P1-001 repo structure, P1-002 Spring Boot (Java 17), P1-003 React (Vite + TS), P1-004 env files (`.env.example`, `application.yml`), P1-005 dev proxy `/api` + `/mcp` → :8080, P1-006 `GET /api/v1/health` | Implemented | Frontend: built and ran. Backend: run `mvn spring-boot:run` |
| 2. Database | P2-001–P2-009: PostgreSQL config, Flyway, all tables, constraints, indexes | **Completed** | Migration applied; 11/11 constraint tests passed on PostgreSQL 16 |
| 3. Auth, organisations, users | Registration, login/logout, JWT security, org scoping, locations, users with temporary passwords, roles, location assignments | Implemented | `WorkflowIT.authenticationRules`, `organisationAndLocationIsolation`; frontend auth tests **passed** |
| 4. Assets | Entity, create, list/search, update, deactivate/retire, reactivate, UI | Implemented (UI **completed**) | `WorkflowIT`, smoke test; UI built and screenshotted |
| 5. Scheduling | Schedule entity, creation, frequencies, next-due calculation, pause/resume, retired-asset handling, UI | Implemented; recurrence engine **completed** | Recurrence verified (20,000 randomised checks); `WorkflowIT.retiredAsset…` |
| 6. Work orders + generation | Entity, manual creation, assignment, listing/filters, scheduler, occurrence tracking, duplicate prevention, overdue calculation, transitions | Implemented; state machine and overdue SQL **completed** | State machine verified; dashboard SQL verified on PostgreSQL; `WorkflowIT` |
| 7. Inspections, submission, review | Checklist, results, failed inspections, repair work orders, submission, review, return, reopen, review history | Implemented (UI **completed**) | `WorkflowIT.failedInspectionLeadsToSeparateRepair`; checklist and action-bar component tests passed |
| 8. Dashboard, history, audit | Summary, due/overdue, pending review, asset history, audit recording, dashboard/history/audit UI | Implemented (SQL and UI **completed**) | Dashboard SQL verified; UI screenshotted |
| 9. MCP | Endpoint (Streamable HTTP), JWT context, 23 tools, permissions + audit, dashboard visibility | Implemented | `McpIT`, smoke test MCP section |
| 10. QA | Unit, integration, frontend, E2E, isolation, security, performance checks | Partly completed | See docs/TESTING.md. Remaining: run `mvn verify`, smoke test, Playwright; load test |
| 11. Deployment + docs | Dockerfiles, compose, nginx, HTTPS guidance, MCP endpoint config, secrets, docs | Implemented (docs **completed**) | Provider selection and public deployment pending (SRS 21.3) |

## Next steps to close the MVP

1. `cd backend && mvn verify` on a machine with Maven Central and Docker; fix anything it reports.
2. Start the stack, run `node scripts/smoke-test.mjs` and `npm run e2e`.
3. Choose a host, deploy (docs/DEPLOYMENT.md), run the smoke test against the public URL, connect Claude.
