# **AssetProof**

## **Software Requirements Specification (SRS)**

**Document Version:** 1.0  
**Document Status:** Draft — Awaiting User Approval  
**Product Type:** Equipment Maintenance and Inspection Management SaaS  
**Target Markets:** India and Global  
**Initial Customer Segment:** Small commercial facilities — schools, colleges, hotels, and gyms  
**Architecture Style:** Modular Monolith  
**Backend:** Java \+ Spring Boot  
**Frontend:** React.js  
**Database:** PostgreSQL  
**External AI Interface:** Claude through Model Context Protocol (MCP)

---

# **1\. Introduction**

## **1.1 Project Overview**

AssetProof is a web-based equipment maintenance and inspection management platform designed for organisations that operate physical equipment across one or more locations.

The system helps facility teams register equipment, plan recurring maintenance, assign technicians, conduct inspections, manage repairs, review completed work, and maintain equipment service history.

AssetProof has two primary interfaces:

1. **Web Application:** Allows users to independently manage assets, schedules, work orders, inspections, users, and operational dashboards.  
2. **Claude Integration:** Allows authorised users to perform business operations through natural-language requests. Claude communicates with AssetProof through MCP tools.

Both interfaces use the same backend services and PostgreSQL database.

AssetProof will not contain AI inference functionality. Claude is an external AI client. AssetProof provides conventional application logic, validation, permissions, scheduling, APIs, and persistent records.

## **1.2 Problem Statement**

Small and medium-sized facilities often manage equipment maintenance through spreadsheets, paper registers, messaging applications, and manual reminders.

This creates several operational problems:

* Equipment records are scattered across different files.  
* Maintenance dates are missed.  
* Managers cannot easily identify overdue maintenance.  
* Technicians receive work instructions through disconnected channels.  
* Inspection results are not consistently recorded.  
* Failed inspections may not lead to tracked repair work.  
* Managers have limited visibility into technician activity.  
* Historical maintenance information is difficult to retrieve.

AssetProof aims to centralise these activities in one system.

## **1.3 Project Objectives**

The system shall:

1. Maintain a central equipment register.  
2. Support multiple locations under one organisation.  
3. Provide role-based access to employees.  
4. Configure recurring preventive maintenance.  
5. Generate work orders automatically when maintenance becomes due.  
6. Allow managers to assign technicians.  
7. Record maintenance and inspection activities.  
8. Support technician submission and manager approval.  
9. Maintain equipment service history.  
10. Display due, overdue, and pending work.  
11. Allow authorised users to perform operations through Claude.  
12. Remain fully usable through its web dashboard without Claude.

## **1.4 Target Users**

* Schools and colleges.  
* Hotels and hospitality facilities.  
* Gyms and fitness centres.  
* Small commercial building operators.  
* Facility management teams.

## **1.5 Expected Outcomes**

A successful first version should allow an organisation to:

* Register its locations and equipment.  
* Configure a maintenance schedule.  
* Automatically receive a work order when an occurrence becomes due.  
* Assign work to a technician.  
* Record maintenance or inspection results.  
* Submit work for manager review.  
* Approve or return work.  
* View equipment history.  
* Perform supported operations through Claude.  
* View and edit Claude-created records in the dashboard.

## **1.6 Definitions**

| Term | Meaning |
| ----- | ----- |
| Organisation | A customer account using AssetProof |
| Location | A facility, campus, hotel branch, or other site |
| Asset | Physical equipment managed by the organisation |
| Maintenance Schedule | A recurring rule defining when maintenance is due |
| Work Order | An individual maintenance, inspection, or repair task |
| Technician | User responsible for carrying out assigned work |
| Inspection | A structured assessment of an asset using checklist items |
| Submission | Technician's declaration that assigned work is finished |
| Review | Manager's decision to approve or return submitted work |
| MCP | Model Context Protocol, used by Claude to access application operations |

---

# **2\. Scope**

## **2.1 Included in the MVP**

* Self-service organisation registration.  
* Initial Admin account creation.  
* Multiple locations per organisation.  
* User creation and invitations.  
* Four user roles.  
* Location-based access control.  
* Asset registration, editing, deactivation, retirement, and reactivation.  
* Recurring maintenance schedules.  
* Automatic work-order generation.  
* Work-order assignment and tracking.  
* Technician completion submission.  
* Manager review and approval.  
* Inspection checklist results.  
* Failed inspection recording.  
* Separate repair work orders.  
* Dashboard for due, overdue, open, and submitted work.  
* Asset service history.  
* Audit records for important actions.  
* REST APIs.  
* Claude MCP integration.  
* Public HTTPS deployment.

## **2.2 Excluded from the MVP**

The following features are deferred:

* Email and SMS notifications.  
* QR code scanning.  
* Photo and document attachments.  
* PDF report generation.  
* Vendor and supplier portals.  
* Maintenance cost accounting.  
* Spare-parts inventory.  
* IoT sensor integration.  
* Predictive maintenance.  
* GPS tracking.  
* Native mobile applications.  
* Advanced analytics and forecasting.  
* AI inference inside AssetProof.  
* Complex customer-configurable workflow builders.

## **2.3 Scope Principle**

The MVP prioritises one complete, reliable workflow over a large number of partially implemented features.

The critical workflow is:

**Register Asset → Create Schedule → Generate Work Order → Assign Technician → Perform Work → Submit → Manager Review → Close → Preserve History**

---

# **3\. User Roles and Access Control**

## **3.1 Organisation Admin**

The Admin has organisation-wide permissions.

Responsibilities:

* Manage organisation details.  
* Manage locations.  
* Create and deactivate users.  
* Assign user roles.  
* Assign users to locations.  
* View and manage organisation assets.  
* Manage schedules and work orders.  
* Review and close submitted work.  
* Reopen completed work.  
* Reactivate retired assets.  
* View audit records.

## **3.2 Facility Manager**

The Manager manages operations within assigned locations.

Responsibilities:

* Register and update assets.  
* Configure maintenance schedules.  
* Create and assign work orders.  
* View location-level maintenance status.  
* Create repair work orders after failed inspections.  
* Review technician submissions.  
* Approve or return submitted work.  
* Reopen completed work where authorised.  
* Reactivate retired assets where authorised.

Managers cannot access locations outside their assigned permissions.

## **3.3 Technician**

Technicians have individual login accounts and can be assigned to multiple authorised locations.

Responsibilities:

* View assigned work orders.  
* View asset information necessary for assigned work.  
* Start work.  
* Update work progress.  
* Record maintenance notes.  
* Complete inspection checklist items.  
* Record failed inspection results.  
* Submit completed work for manager review.

Technicians cannot:

* Manage organisation settings.  
* Manage users.  
* Create or edit maintenance schedules.  
* Approve their own submitted work.  
* Close work orders directly.

## **3.4 Viewer**

Viewers have read-only access to permitted information.

They can:

* View the dashboard.  
* View permitted assets.  
* View maintenance schedules.  
* View work orders.  
* View service history.

They cannot create, update, assign, submit, approve, or delete records.

## **3.5 Permission Matrix**

| Function | Admin | Manager | Technician | Viewer |
| ----- | ----- | ----- | ----- | ----- |
| Manage organisation | Yes | No | No | No |
| Manage locations | Yes | Assigned locations | No | No |
| Manage users | Yes | No | No | No |
| Manage assets | Yes | Yes | No | No |
| Manage schedules | Yes | Yes | No | No |
| Create work orders | Yes | Yes | No | No |
| Assign work | Yes | Yes | No | No |
| Update assigned work | Yes | Yes | Yes | No |
| Submit work | Yes | Yes | Yes | No |
| Review and close | Yes | Yes | No | No |
| Reopen completed work | Yes | Yes | No | No |
| View permitted history | Yes | Yes | Assigned work | Yes |

All permissions are additionally restricted by organisation and authorised location.

---

# **4\. Functional Requirements**

Priority definitions:

* **High:** Required for the core MVP.  
* **Medium:** Important but can be implemented after the core workflow.  
* **Low:** Optional enhancement.

## **FR-001: Organisation Registration**

**Priority:** High

The system shall allow a new customer to register an organisation.

Inputs:

* Organisation name.  
* Admin name.  
* Admin email.  
* Password.  
* Country.  
* Time zone.

Expected behaviour:

1. Validate registration details.  
2. Prevent duplicate account registration for the same email where applicable.  
3. Create the organisation.  
4. Create the initial Admin account.  
5. Associate the Admin with the organisation.  
6. Create an authenticated session after successful registration or require login.

Output:

* Organisation record.  
* Admin user record.  
* Registration success response.

Acceptance criteria:

* A valid user can register an organisation.  
* The initial user receives Admin permissions.  
* The new organisation's records are isolated from other organisations.  
* Invalid registration data is rejected.

## **FR-002: Authentication**

**Priority:** High

The system shall provide secure login and logout.

Inputs:

* Email.  
* Password.

Expected behaviour:

* Validate credentials.  
* Create an authenticated session or token.  
* Reject invalid credentials.  
* Support logout.  
* Protect authenticated resources.

Acceptance criteria:

* Valid credentials grant access.  
* Invalid credentials do not grant access.  
* Unauthenticated users cannot access protected application functions.

## **FR-003: Location Management**

**Priority:** High

An organisation can have multiple locations.

Location fields:

* Location ID.  
* Organisation ID.  
* Location name.  
* Address.  
* City.  
* State or region.  
* Country.  
* Time zone.  
* Status.  
* Created timestamp.  
* Updated timestamp.

Expected behaviour:

* Admin can create and manage locations.  
* Manager can manage assigned locations only.  
* Assets must belong to a location.  
* Users can be assigned to multiple authorised locations.

Acceptance criteria:

* A location cannot belong to another organisation.  
* A user cannot access an unauthorised location.  
* An asset cannot be assigned to a location outside its organisation.

## **FR-004: User Management**

**Priority:** High

Admin can create users or send invitations.

User fields:

* User ID.  
* Organisation ID.  
* Full name.  
* Email.  
* Password credential or invitation state.  
* Role.  
* Account status.  
* Created timestamp.

The system shall support:

* Admin.  
* Facility Manager.  
* Technician.  
* Viewer.

A user may be assigned to multiple locations through a user-location relationship.

Acceptance criteria:

* Admin can create or invite a user.  
* Users are associated with one organisation.  
* A Manager or Technician can be assigned to multiple authorised locations.  
* Deactivated users cannot authenticate.  
* Historical records retain references to deactivated users.

## **FR-005: Asset Management**

**Priority:** High

The system shall allow authorised users to register and manage equipment.

Asset fields:

* Asset ID.  
* Organisation ID.  
* Location ID.  
* Asset code.  
* Asset name.  
* Category.  
* Manufacturer.  
* Model.  
* Serial number.  
* Installation date.  
* Purchase date (optional).  
* Warranty end date (optional).  
* Supplier (optional).  
* Description.  
* Asset status.  
* Created timestamp.  
* Updated timestamp.

Asset statuses:

* ACTIVE.  
* DEACTIVATED.  
* RETIRED.

Expected behaviour:

* Admin and Manager can create, view, and edit assets.  
* Asset code must be unique within an organisation.  
* Deactivation prevents normal operational use without deleting history.  
* Retirement prevents new recurring maintenance work from being generated.  
* Authorised Admin or Manager can reactivate a retired asset.  
* Reactivation preserves historical records.

Acceptance criteria:

* An asset is associated with one organisation and one location.  
* Duplicate asset codes within an organisation are rejected.  
* Retiring an asset does not delete its work orders or inspection records.  
* Reactivating an asset does not erase its history.

## **FR-006: Maintenance Schedule Management**

**Priority:** High

The system shall allow Admins and Managers to create recurring maintenance schedules.

Schedule fields:

* Schedule ID.  
* Asset ID.  
* Schedule name.  
* Description.  
* Frequency type.  
* Interval value.  
* Start date.  
* Next due date.  
* Time zone.  
* Status.  
* Created by.  
* Created timestamp.  
* Updated timestamp.

Supported frequency types:

* Daily.  
* Weekly.  
* Monthly.  
* Custom number of days.

Expected behaviour:

* A schedule is associated with one asset.  
* Users can create, update, pause, and resume schedules.  
* A schedule determines future maintenance occurrences.  
* The schedule generates work orders automatically when an occurrence becomes due.  
* Schedules are paused when the associated asset is retired.  
* A paused schedule must not generate new work orders.

Acceptance criteria:

* A valid recurrence can be saved.  
* Next due date is calculated consistently.  
* Paused schedules do not generate work.  
* Retired assets do not generate new scheduled work.

## **FR-007: Automatic Work-Order Generation**

**Priority:** High

The system shall generate a work order when a maintenance occurrence becomes due.

Expected behaviour:

1. A background scheduling process identifies due occurrences.  
2. The system checks whether the same occurrence already has a work order.  
3. If no work order exists, it creates one.  
4. If the original occurrence already has an open or overdue work order, the system does not create a duplicate.  
5. The original overdue work order remains visible until resolved or cancelled.  
6. Future occurrences continue according to the schedule after the applicable occurrence is handled.

Each generated work order shall reference:

* Its asset.  
* Its maintenance schedule.  
* Its scheduled occurrence.

Acceptance criteria:

* A due occurrence generates a work order.  
* Repeated scheduler execution does not create duplicate work orders for the same occurrence.  
* Missed maintenance remains visible as overdue.  
* Retired assets do not generate future scheduled work.

## **FR-008: Work-Order Creation**

**Priority:** High

Admin and Manager can create work orders manually.

Work-order fields:

* Work Order ID.  
* Organisation ID.  
* Location ID.  
* Asset ID.  
* Schedule ID (optional).  
* Work type.  
* Title.  
* Description.  
* Priority.  
* Due date.  
* Assigned technician.  
* Status.  
* Created by.  
* Created timestamp.  
* Updated timestamp.

Supported work types:

* PREVENTIVE\_MAINTENANCE.  
* INSPECTION.  
* REPAIR.  
* CORRECTIVE\_MAINTENANCE.

Supported priorities:

* LOW.  
* MEDIUM.  
* HIGH.  
* CRITICAL.

Acceptance criteria:

* A work order must reference a valid asset.  
* Work order and asset must belong to the same organisation.  
* Due date and priority must be validated.  
* Manual and automatically generated work orders must be distinguishable.

## **FR-009: Technician Assignment**

**Priority:** High

Admin and Manager can assign work orders to authorised technicians.

Expected behaviour:

* Only active technicians can be assigned.  
* Technician must belong to the same organisation.  
* Technician must be authorised for the work order's location.  
* Reassignment must be recorded in audit history.

Acceptance criteria:

* An unauthorised technician cannot be assigned.  
* Reassignment updates the current assignment.  
* Previous assignment information remains auditable.

## **FR-010: Work-Order Execution**

**Priority:** High

Technicians can view and update assigned work.

Expected behaviour:

* Technician starts work.  
* Work order changes to IN\_PROGRESS.  
* Technician records notes and progress.  
* Technician records checklist results when applicable.  
* Technician submits work when finished.

Acceptance criteria:

* A Technician can update only authorised assigned work.  
* Invalid status transitions are rejected.  
* Work execution changes are persisted.

## **FR-011: Inspection Checklist**

**Priority:** High

Inspection work orders shall support checklist results.

Each checklist item contains:

* Item ID.  
* Work Order ID.  
* Item description.  
* Result.  
* Notes.

Supported results:

* PASS.  
* FAIL.  
* NOT\_APPLICABLE.

Expected behaviour:

* Technician records a result for each required checklist item.  
* Notes may be recorded.  
* Failed items remain visible in inspection history.  
* Required checklist items must be completed before submission.

Acceptance criteria:

* A required checklist cannot be silently skipped.  
* A failed result is preserved.  
* Inspection results are linked to the work order and asset.

## **FR-012: Failed Inspection and Repair**

**Priority:** High

A failed inspection shall be recorded as a failed result.

Expected behaviour:

* The system stores the failure and related notes.  
* The failed inspection remains in history.  
* A Manager can create a separate repair work order.  
* The repair work order references the asset and may reference the originating inspection work order.  
* The repair is tracked independently.

Acceptance criteria:

* A failed inspection does not automatically become a successful inspection.  
* A repair work order can be created by an authorised Manager.  
* The relationship between the failed inspection and repair is preserved.

## **FR-013: Completion Submission**

**Priority:** High

A Technician shall submit a work order after completing the required work.

Expected behaviour:

* Completion notes are required.  
* Required checklist results must be present.  
* The status changes from IN\_PROGRESS to SUBMITTED.  
* The submission timestamp and submitting user are recorded.  
* The Technician cannot directly close the work order.

Acceptance criteria:

* Incomplete work cannot be submitted.  
* Submission creates a reviewable record.  
* The work order becomes available to an authorised Manager for review.

## **FR-014: Manager Review and Approval**

**Priority:** High

Manager or Admin shall review submitted work.

Possible actions:

* Approve and close.  
* Return for correction.

Expected behaviour:

* Approval changes status to COMPLETED.  
* Return changes status to IN\_PROGRESS.  
* Return requires a reason.  
* Review decision, reviewer, and timestamp are recorded.  
* Completed work can be reopened only by authorised Admin or Manager.  
* Reopening preserves the original completion and review history.

Acceptance criteria:

* Technician cannot approve their own submission.  
* Only authorised roles can close work.  
* Returned work becomes actionable again.  
* Reopening is auditable.

## **FR-015: Work-Order Lifecycle**

**Priority:** High

Supported statuses:

* OPEN.  
* ASSIGNED.  
* IN\_PROGRESS.  
* ON\_HOLD.  
* SUBMITTED.  
* COMPLETED.  
* CANCELLED.

Primary flow:

OPEN → ASSIGNED → IN\_PROGRESS → SUBMITTED → COMPLETED

Additional transitions:

* IN\_PROGRESS → ON\_HOLD.  
* ON\_HOLD → IN\_PROGRESS.  
* SUBMITTED → IN\_PROGRESS, when returned for correction.  
* COMPLETED → IN\_PROGRESS, when reopened by authorised Admin or Manager.  
* Eligible non-final work → CANCELLED, subject to permission and validation.

The backend shall validate all state transitions.

## **FR-016: Dashboard**

**Priority:** High

The dashboard shall display operational summaries based on the current user's permissions.

Dashboard information:

* Total active assets.  
* Assets requiring attention.  
* Open work orders.  
* Assigned work orders.  
* In-progress work orders.  
* Submitted work awaiting review.  
* Overdue work orders.  
* Upcoming maintenance.  
* Upcoming inspections.

Expected behaviour:

* Admin sees organisation-wide permitted information.  
* Manager sees assigned locations.  
* Technician sees relevant assigned work.  
* Viewer sees permitted read-only information.

Overdue is derived from the due date and applicable work-order status. It is not a manually assigned status.

## **FR-017: Asset Service History**

**Priority:** High

The system shall maintain a historical record of asset-related activity.

History shall include:

* Maintenance work orders.  
* Inspection results.  
* Repair work orders.  
* Completion submissions.  
* Manager reviews.  
* Reopening events.  
* Asset status changes.  
* Relevant schedule changes.

Acceptance criteria:

* Retiring an asset does not erase history.  
* Users can view history according to their permissions.  
* Historical references remain available when a user is deactivated.

## **FR-018: Audit Logging**

**Priority:** High

The system shall record important business actions.

Audit events include:

* Organisation creation.  
* User creation and deactivation.  
* Asset creation and status changes.  
* Schedule creation and changes.  
* Work-order creation.  
* Assignment and reassignment.  
* Status changes.  
* Inspection submission.  
* Manager review.  
* Work reopening.  
* MCP-originated operations.

Audit fields:

* Audit ID.  
* Organisation ID.  
* Actor user ID.  
* Action.  
* Entity type.  
* Entity ID.  
* Timestamp.  
* Relevant change summary.

Audit records shall not be editable through normal application operations.

## **FR-019: REST API**

**Priority:** High

The backend shall expose REST APIs for all required web application operations.

The API shall:

* Validate requests.  
* Authenticate users.  
* Enforce permissions.  
* Apply business rules.  
* Persist valid changes.  
* Return structured responses.  
* Return meaningful error codes.

## **FR-020: Claude MCP Integration**

**Priority:** High

The system shall expose business operations through MCP tools.

Initial tools:

| Tool | Purpose |
| ----- | ----- |
| create\_asset | Register equipment |
| get\_asset | Retrieve one asset |
| list\_assets | List permitted assets |
| update\_asset | Update asset details |
| create\_maintenance\_schedule | Create a recurring schedule |
| list\_due\_work | Retrieve due work |
| list\_overdue\_work | Retrieve overdue work |
| create\_work\_order | Create a work order |
| assign\_work\_order | Assign a technician |
| update\_work\_order | Update permitted work details |
| submit\_work\_order | Submit technician completion |
| review\_work\_order | Approve or return submitted work |
| get\_asset\_history | Retrieve asset history |

MCP operations shall:

* Use the authenticated connected user's identity.  
* Enforce the same permissions as the web application.  
* Use the same backend business services.  
* Persist changes in the same PostgreSQL database.  
* Return clear success and error results.  
* Never trust arbitrary organisation IDs or user IDs supplied by the model as proof of authority.

The application shall not call an AI inference provider.

## **FR-021: Web and Claude Data Consistency**

**Priority:** High

Records created or updated through Claude shall be visible in the web dashboard.

Records created or updated through the dashboard shall be available through authorised MCP operations.

Both interfaces shall use the same backend rules and database.

Acceptance criteria:

* A record created through Claude can be viewed in the dashboard.  
* A record edited through the dashboard is reflected in later authorised retrieval through MCP.  
* Neither interface bypasses validation or authorisation.

## **FR-022: Asset Retirement and Reactivation**

**Priority:** High

An authorised Admin or Manager can retire an asset.

Expected behaviour:

* Asset status changes to RETIRED.  
* Associated schedules are paused.  
* New scheduled work is not generated.  
* Historical work remains available.  
* Authorised Admin or Manager can reactivate the asset.  
* Reactivation does not automatically erase or rewrite historical data.

---

# **5\. Business Rules**

| ID | Business rule |
| ----- | ----- |
| BR-001 | Every business record belongs to one organisation. |
| BR-002 | An organisation can have multiple locations. |
| BR-003 | Every asset belongs to one organisation and one location. |
| BR-004 | Asset code is unique within an organisation. |
| BR-005 | Users can access only their own organisation's records. |
| BR-006 | Managers can access only assigned locations. |
| BR-007 | Technicians can be assigned to multiple authorised locations. |
| BR-008 | Only Admin and Manager can manage maintenance schedules. |
| BR-009 | A maintenance schedule belongs to one asset. |
| BR-010 | A scheduled occurrence must not generate duplicate work orders. |
| BR-011 | Missed recurring maintenance remains as the original overdue work order. |
| BR-012 | Retiring an asset pauses its maintenance schedules. |
| BR-013 | Failed inspections remain recorded as failed. |
| BR-014 | A Manager may create a separate repair work order after a failed inspection. |
| BR-015 | Technician completion requires submission. |
| BR-016 | Only Admin or Manager can approve and close submitted work. |
| BR-017 | A Manager may return submitted work for correction. |
| BR-018 | Only Admin or Manager can reopen completed work. |
| BR-019 | Reopening must preserve original completion and review history. |
| BR-020 | Deactivated users retain historical references. |
| BR-021 | Retired assets retain historical records. |
| BR-022 | Overdue status is derived from due date and work status. |
| BR-023 | MCP operations follow the same business rules as REST operations. |
| BR-024 | No AI inference API calls are made by AssetProof. |

---

# **6\. Non-Functional Requirements**

The original assignment specifies public availability and the absence of AI inference inside the application, but does not define numerical performance or availability targets. The following measurable targets are proposed engineering targets and require approval.

## **6.1 Performance**

**Recommended targets:**

* Typical dashboard and API read requests should complete within 2 seconds under the agreed MVP test load.  
* Typical create/update requests should complete within 2 seconds, excluding external network delays.  
* Paginated list endpoints should avoid returning unbounded datasets.  
* Scheduler execution should be efficient enough for the initial customer scale.

## **6.2 Security**

* All public traffic must use HTTPS.  
* Passwords must be stored using a secure one-way password hashing algorithm.  
* Authentication credentials must never be exposed in API responses or logs.  
* All endpoints must enforce server-side authorisation.  
* Organisation and location isolation must be enforced on every relevant query.  
* Secrets must be stored in environment variables or a managed secret store.  
* Inputs must be validated on the backend.  
* Database access must use parameterised queries or safe ORM operations.  
* CORS must be restricted to approved application origins.  
* Sensitive actions must be auditable.

## **6.3 Reliability**

* Business operations must be transactional where multiple related records are changed.  
* Scheduler execution must be safe to retry.  
* Duplicate scheduled work must be prevented through database constraints or equivalent transactional safeguards.  
* Failed operations must return a clear error without leaving partial business records.  
* Historical records must not be removed by ordinary asset or user deactivation.

## **6.4 Availability**

The assignment requires a live, publicly accessible application.

**Recommended MVP target:** 99% monthly availability, excluding planned maintenance and third-party hosting outages. This is a target, not a guarantee.

## **6.5 Scalability**

* Use a modular monolith for the MVP.  
* Separate modules by business responsibility.  
* Use pagination and database indexes.  
* Avoid unnecessary microservices.  
* Keep the MCP interface separate from business logic so additional clients can be supported later.

## **6.6 Maintainability**

* Use clear naming and consistent package structure.  
* Separate controllers, services, repositories, entities, and DTOs.  
* Centralise business rules in service-layer components.  
* Add automated tests for important rules.  
* Maintain API and database documentation.  
* Use database migrations.

## **6.7 Usability**

* Provide clear navigation for each role.  
* Show meaningful empty, loading, success, and error states.  
* Use readable status labels and priority indicators.  
* Keep common workflows short.  
* Provide confirmation for destructive or high-impact actions.  
* Support common desktop and mobile browser sizes.

## **6.8 Compatibility**

* Support current versions of major desktop browsers.  
* Provide a responsive web interface.  
* MCP integration must follow the supported protocol version of the selected SDK and Claude client.

## **6.9 Data Integrity**

* Use primary and foreign keys.  
* Enforce unique asset codes per organisation.  
* Enforce valid status values.  
* Prevent cross-organisation relationships.  
* Preserve historical records.  
* Use transactions for multi-step state changes.

---

# **7\. Technology Stack**

The following stack is recommended for the MVP. It is a proposed selection, not a requirement from the original assignment.

| Layer | Technology | Purpose | Status |
| ----- | ----- | ----- | ----- |
| Frontend | React.js | Web dashboard | Proposed |
| Language | JavaScript or TypeScript | Frontend development | TypeScript recommended |
| Backend | Java \+ Spring Boot | REST APIs and business logic | Proposed |
| Database | PostgreSQL | Persistent relational records | Proposed |
| ORM | Spring Data JPA / Hibernate | Database access | Proposed |
| API | REST | Web application communication | Required architecture choice |
| MCP | Java-compatible MCP SDK | Claude integration | Required capability; SDK to be selected |
| Authentication | Spring Security | Login and access control | Proposed |
| Database migrations | Flyway | Versioned schema changes | Recommended |
| Backend testing | JUnit 5, Mockito | Unit tests | Recommended |
| API integration testing | Spring Boot Test | Service and API tests | Recommended |
| Frontend testing | Vitest and React Testing Library | Component tests | Recommended |
| Browser testing | Playwright | End-to-end tests | Recommended |
| API documentation | OpenAPI / Swagger | API documentation | Recommended |
| Build | Maven | Backend dependency and build management | Proposed |
| Version control | Git | Source control | Recommended |
| Deployment | Public cloud hosting | Public access | Required outcome; provider TBD |
| Logging | SLF4J / Logback | Application logs | Recommended |

## **7.1 Why a Modular Monolith?**

AssetProof has several connected business modules, but the MVP does not require independent microservices.

A modular monolith:

* Is simpler to develop and deploy.  
* Allows transactional business operations.  
* Reduces infrastructure complexity.  
* Keeps business modules organised.  
* Can be separated into services later if justified.

## **7.2 No AI Inference Rule**

The backend shall not:

* Store OpenAI or Anthropic inference API keys.  
* Call AI model inference endpoints.  
* Depend on paid AI model calls.  
* Use an AI model to execute business rules.

Claude is the external reasoning interface. AssetProof remains a conventional software application.

---

# **8\. System Architecture**

## **8.1 High-Level Architecture**

```
flowchart TB
    U[User]
    C[Claude Client]
    W[React Web Dashboard]
    M[MCP Interface]
    R[REST API]
    S[Spring Boot Business Services]
    DB[(PostgreSQL)]
    JOB[Maintenance Scheduler]

    U --> C
    U --> W
    C --> M
    W --> R
    M --> S
    R --> S
    JOB --> S
    S --> DB
```

## **8.2 Component Responsibilities**

### **React Frontend**

* Login and registration.  
* Dashboard.  
* Asset management screens.  
* Schedule management.  
* Work-order management.  
* Inspection screens.  
* User management.  
* History views.

### **Spring Boot Backend**

* Authentication.  
* Authorisation.  
* Organisation and location isolation.  
* Business validation.  
* Asset operations.  
* Scheduling.  
* Work-order lifecycle.  
* Inspection and repair operations.  
* Audit logging.  
* REST APIs.  
* MCP business operations.

### **PostgreSQL**

* Stores organisation data.  
* Stores user and location data.  
* Stores assets and schedules.  
* Stores work orders and inspection results.  
* Stores audit records.

### **Scheduler**

* Checks due maintenance occurrences.  
* Creates work orders.  
* Prevents duplicate work for an occurrence.  
* Pauses generation for retired assets or paused schedules.

### **MCP Interface**

* Exposes authorised operations to Claude.  
* Validates tool inputs.  
* Passes authenticated identity and request context to business services.  
* Returns structured results.

## **8.3 Request Flow: Web Dashboard**

1. User logs in.  
2. Frontend receives an authenticated session or token.  
3. User performs an operation.  
4. Frontend calls a REST endpoint.  
5. Backend authenticates and authorises the request.  
6. Service validates business rules.  
7. Repository accesses PostgreSQL.  
8. Backend returns the result.  
9. Frontend updates the interface.

## **8.4 Request Flow: Claude**

1. User asks Claude to perform an operation.  
2. Claude discovers the available MCP tool.  
3. Claude submits the tool request.  
4. MCP interface validates the request and authenticated user context.  
5. Backend checks organisation, location, role, and business rules.  
6. Business service persists the operation.  
7. MCP returns the result.  
8. The user can open the web dashboard and view the created record.

---

# **9\. Database Design**

## **9.1 Core Entities**

### **Organisation**

| Field | Type | Notes |
| ----- | ----- | ----- |
| id | UUID | Primary key |
| name | VARCHAR(150) | Required |
| country | VARCHAR(100) | Required |
| timezone | VARCHAR(80) | Required |
| status | VARCHAR(20) | Active/deactivated |
| created\_at | TIMESTAMP | Creation time |
| updated\_at | TIMESTAMP | Last update |

### **Location**

| Field | Type | Notes |
| ----- | ----- | ----- |
| id | UUID | Primary key |
| organisation\_id | UUID | Foreign key |
| name | VARCHAR(150) | Required |
| address | TEXT | Optional |
| city | VARCHAR(100) | Optional |
| region | VARCHAR(100) | Optional |
| country | VARCHAR(100) | Required |
| timezone | VARCHAR(80) | Optional override |
| status | VARCHAR(20) | Active/deactivated |
| created\_at | TIMESTAMP | Creation time |

### **User**

| Field | Type | Notes |
| ----- | ----- | ----- |
| id | UUID | Primary key |
| organisation\_id | UUID | Foreign key |
| full\_name | VARCHAR(150) | Required |
| email | VARCHAR(255) | Required |
| password\_hash | VARCHAR(255) | Nullable while invitation pending |
| role | VARCHAR(30) | Required |
| status | VARCHAR(20) | Active/invited/deactivated |
| created\_at | TIMESTAMP | Creation time |

### **UserLocation**

| Field | Type | Notes |
| ----- | ----- | ----- |
| user\_id | UUID | Foreign key |
| location\_id | UUID | Foreign key |
| assigned\_at | TIMESTAMP | Assignment time |

Composite primary key: user\_id \+ location\_id.

### **Asset**

| Field | Type | Notes |
| ----- | ----- | ----- |
| id | UUID | Primary key |
| organisation\_id | UUID | Foreign key |
| location\_id | UUID | Foreign key |
| asset\_code | VARCHAR(80) | Unique per organisation |
| name | VARCHAR(150) | Required |
| category | VARCHAR(100) | Required |
| manufacturer | VARCHAR(150) | Optional |
| model | VARCHAR(150) | Optional |
| serial\_number | VARCHAR(150) | Optional |
| installation\_date | DATE | Optional |
| purchase\_date | DATE | Optional |
| warranty\_end\_date | DATE | Optional |
| description | TEXT | Optional |
| status | VARCHAR(20) | Required |
| created\_at | TIMESTAMP | Creation time |
| updated\_at | TIMESTAMP | Last update |

### **MaintenanceSchedule**

| Field | Type | Notes |
| ----- | ----- | ----- |
| id | UUID | Primary key |
| organisation\_id | UUID | Tenant scope |
| asset\_id | UUID | Foreign key |
| name | VARCHAR(150) | Required |
| frequency\_type | VARCHAR(20) | DAILY/WEEKLY/MONTHLY/CUSTOM\_DAYS |
| interval\_days | INTEGER | Used for custom-day interval |
| start\_date | DATE | Required |
| next\_due\_date | DATE | Required |
| status | VARCHAR(20) | ACTIVE/PAUSED |
| created\_by | UUID | User reference |
| created\_at | TIMESTAMP | Creation time |
| updated\_at | TIMESTAMP | Last update |

### **WorkOrder**

| Field | Type | Notes |
| ----- | ----- | ----- |
| id | UUID | Primary key |
| organisation\_id | UUID | Tenant scope |
| location\_id | UUID | Foreign key |
| asset\_id | UUID | Foreign key |
| schedule\_id | UUID | Nullable foreign key |
| scheduled\_occurrence\_date | DATE | Nullable for manual jobs |
| work\_type | VARCHAR(40) | Required |
| title | VARCHAR(200) | Required |
| description | TEXT | Optional |
| priority | VARCHAR(20) | Required |
| due\_date | DATE | Required |
| assigned\_to | UUID | Nullable user reference |
| status | VARCHAR(20) | Required |
| created\_by | UUID | User reference |
| submitted\_at | TIMESTAMP | Nullable |
| completed\_at | TIMESTAMP | Nullable |
| created\_at | TIMESTAMP | Creation time |
| updated\_at | TIMESTAMP | Last update |

For scheduled work, the combination of schedule\_id and scheduled\_occurrence\_date must be unique. This is a key protection against duplicate work generation.

### **InspectionChecklistItem**

| Field | Type | Notes |
| ----- | ----- | ----- |
| id | UUID | Primary key |
| work\_order\_id | UUID | Foreign key |
| description | VARCHAR(250) | Required |
| is\_required | BOOLEAN | Required |

### **InspectionResult**

| Field | Type | Notes |
| ----- | ----- | ----- |
| id | UUID | Primary key |
| checklist\_item\_id | UUID | Foreign key |
| result | VARCHAR(20) | PASS/FAIL/NOT\_APPLICABLE |
| notes | TEXT | Optional |
| recorded\_by | UUID | User reference |
| recorded\_at | TIMESTAMP | Record time |

### **WorkOrderReview**

| Field | Type | Notes |
| ----- | ----- | ----- |
| id | UUID | Primary key |
| work\_order\_id | UUID | Foreign key |
| reviewer\_id | UUID | User reference |
| decision | VARCHAR(20) | APPROVED/RETURNED |
| comments | TEXT | Required for return |
| reviewed\_at | TIMESTAMP | Review time |

### **AuditLog**

| Field | Type | Notes |
| ----- | ----- | ----- |
| id | UUID | Primary key |
| organisation\_id | UUID | Tenant scope |
| actor\_user\_id | UUID | User reference |
| action | VARCHAR(100) | Action name |
| entity\_type | VARCHAR(50) | Entity type |
| entity\_id | UUID | Entity reference |
| change\_summary | JSONB | Relevant change details |
| created\_at | TIMESTAMP | Event time |

## **9.2 Entity Relationships**

```
erDiagram
    ORGANISATION ||--o{ LOCATION : owns
    ORGANISATION ||--o{ USER : contains
    USER ||--o{ USER_LOCATION : assigned
    LOCATION ||--o{ USER_LOCATION : permits
    LOCATION ||--o{ ASSET : contains
    ORGANISATION ||--o{ ASSET : owns
    ASSET ||--o{ MAINTENANCE_SCHEDULE : has
    ASSET ||--o{ WORK_ORDER : receives
    MAINTENANCE_SCHEDULE ||--o{ WORK_ORDER : generates
    WORK_ORDER ||--o{ INSPECTION_CHECKLIST_ITEM : contains
    INSPECTION_CHECKLIST_ITEM ||--o| INSPECTION_RESULT : records
    WORK_ORDER ||--o{ WORK_ORDER_REVIEW : reviewed
    ORGANISATION ||--o{ AUDIT_LOG : records
```

## **9.3 Database Constraints**

* All primary keys use UUIDs.  
* Foreign keys enforce relationships.  
* Asset code is unique within an organisation.  
* Email uniqueness is enforced within the agreed account model.  
* Scheduled occurrence uniqueness prevents duplicate work orders.  
* Organisation ownership must be validated for related records.  
* Status values must be restricted to supported values.  
* Historical records must not be physically deleted during normal operations.

## **9.4 Indexing Strategy**

Recommended indexes:

* organisation\_id on tenant-owned tables.  
* location\_id on assets and work orders.  
* asset\_id on schedules and work orders.  
* assigned\_to and status on work orders.  
* due\_date and status on work orders.  
* next\_due\_date and status on schedules.  
* email on users.  
* organisation\_id \+ asset\_code on assets.  
* schedule\_id \+ scheduled\_occurrence\_date on generated work orders.

---

# **10\. API Specifications**

Base path: `/api/v1`

All endpoints require authentication unless explicitly stated.

## **10.1 Authentication**

| Method | Endpoint | Purpose |
| ----- | ----- | ----- |
| POST | /auth/register | Register organisation and initial Admin |
| POST | /auth/login | Authenticate |
| POST | /auth/logout | Logout |
| GET | /auth/me | Retrieve current user |

## **10.2 Locations and Users**

| Method | Endpoint | Purpose |
| ----- | ----- | ----- |
| POST | /locations | Create location |
| GET | /locations | List permitted locations |
| GET | /locations/{id} | Get location |
| PUT | /locations/{id} | Update location |
| POST | /users | Create or invite user |
| GET | /users | List organisation users |
| PUT | /users/{id} | Update user |
| PATCH | /users/{id}/status | Deactivate/reactivate user |
| PUT | /users/{id}/locations | Update location assignments |

## **10.3 Assets**

| Method | Endpoint | Purpose |
| ----- | ----- | ----- |
| POST | /assets | Create asset |
| GET | /assets | List assets |
| GET | /assets/{id} | Get asset |
| PUT | /assets/{id} | Update asset |
| PATCH | /assets/{id}/status | Change asset status |
| GET | /assets/{id}/history | Retrieve asset history |

## **10.4 Maintenance Schedules**

| Method | Endpoint | Purpose |
| ----- | ----- | ----- |
| POST | /schedules | Create schedule |
| GET | /schedules | List schedules |
| GET | /schedules/{id} | Get schedule |
| PUT | /schedules/{id} | Update schedule |
| POST | /schedules/{id}/pause | Pause schedule |
| POST | /schedules/{id}/resume | Resume schedule |

## **10.5 Work Orders**

| Method | Endpoint | Purpose |
| ----- | ----- | ----- |
| POST | /work-orders | Create work order |
| GET | /work-orders | List permitted work |
| GET | /work-orders/{id} | Get work order |
| PUT | /work-orders/{id} | Update permitted fields |
| POST | /work-orders/{id}/assign | Assign technician |
| POST | /work-orders/{id}/start | Start work |
| POST | /work-orders/{id}/hold | Put work on hold |
| POST | /work-orders/{id}/submit | Submit completion |
| POST | /work-orders/{id}/review | Approve or return |
| POST | /work-orders/{id}/reopen | Reopen completed work |
| POST | /work-orders/{id}/cancel | Cancel eligible work |

## **10.6 Inspections**

| Method | Endpoint | Purpose |
| ----- | ----- | ----- |
| GET | /work-orders/{id}/checklist | Retrieve checklist |
| PUT | /work-orders/{id}/inspection-results | Save checklist results |
| POST | /work-orders/{id}/repair-work-order | Create related repair work order |

## **10.7 Dashboard**

| Method | Endpoint | Purpose |
| ----- | ----- | ----- |
| GET | /dashboard/summary | Dashboard counts |
| GET | /dashboard/overdue | Overdue work |
| GET | /dashboard/upcoming | Upcoming work |
| GET | /dashboard/pending-review | Submitted work awaiting review |

## **10.8 API Response Format**

Success response example:

```
{
  "success": true,
  "message": "Asset created successfully",
  "data": {
    "id": "generated-uuid",
    "assetCode": "GEN-001",
    "name": "Generator"
  }
}
```

Error response example:

```
{
  "success": false,
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Asset code already exists",
    "details": []
  }
}
```

## **10.9 HTTP Status Codes**

| Status | Meaning |
| ----- | ----- |
| 200 | Successful request |
| 201 | Resource created |
| 204 | Successful request with no response body |
| 400 | Invalid request |
| 401 | Unauthenticated |
| 403 | Not authorised |
| 404 | Resource not found |
| 409 | Business rule or duplicate conflict |
| 422 | Validation or state-transition failure |
| 500 | Unexpected server error |

---

# **11\. MCP Tool Specification**

MCP tools shall expose meaningful business operations, not just static data.

## **11.1 Initial Tool Set**

### **create\_asset**

Inputs:

* asset name.  
* asset code.  
* category.  
* location.  
* optional manufacturer, model, serial number, and dates.

Output:

* Created asset details.

Permission:

* Admin or Manager for the asset's location.

### **list\_assets**

Inputs:

* Optional location.  
* Optional category.  
* Optional status.  
* Pagination.

Output:

* Permitted asset records.

Permission:

* Any role with asset-read access.

### **create\_maintenance\_schedule**

Inputs:

* Asset ID.  
* Schedule name.  
* Frequency type.  
* Interval.  
* Start date.

Output:

* Created schedule.

Permission:

* Admin or Manager.

### **list\_overdue\_work**

Inputs:

* Optional location.  
* Optional technician.  
* Pagination.

Output:

* Permitted overdue work orders.

Permission:

* Based on role and location.

### **create\_work\_order**

Inputs:

* Asset ID.  
* Work type.  
* Title.  
* Description.  
* Priority.  
* Due date.

Output:

* Created work order.

Permission:

* Admin or Manager.

### **assign\_work\_order**

Inputs:

* Work-order ID.  
* Technician ID.

Output:

* Updated assignment.

Permission:

* Admin or Manager.

### **submit\_work\_order**

Inputs:

* Work-order ID.  
* Completion notes.  
* Required checklist results.

Output:

* Submitted work-order details.

Permission:

* Assigned Technician or another explicitly authorised role.

### **review\_work\_order**

Inputs:

* Work-order ID.  
* Decision.  
* Review comments.

Output:

* Updated status and review information.

Permission:

* Admin or Manager.

### **get\_asset\_history**

Inputs:

* Asset ID.

Output:

* Maintenance, inspection, repair, and relevant status history.

Permission:

* Role and location dependent.

## **11.2 MCP Security Rules**

* MCP must authenticate the connected user.  
* Organisation identity must come from trusted authenticated context.  
* Location permissions must be checked by backend services.  
* Tool arguments must be validated.  
* MCP must not bypass REST business rules.  
* Sensitive fields must not be exposed unnecessarily.  
* Every mutating tool call must create an audit event.  
* MCP errors must be understandable and structured.

---

# **12\. User Interface Requirements**

## **12.1 Public Pages**

### **Registration Page**

* Organisation name.  
* Admin details.  
* Email and password.  
* Country and time zone.  
* Registration action.

### **Login Page**

* Email.  
* Password.  
* Login action.  
* Validation and error messages.

## **12.2 Authenticated Pages**

### **Dashboard**

* Asset summary.  
* Open work orders.  
* Due and overdue work.  
* Pending approvals.  
* Upcoming maintenance.  
* Location filter based on permissions.

### **Asset List**

* Search and filter.  
* Asset name and code.  
* Category.  
* Location.  
* Status.  
* Add asset action.

### **Asset Details**

* Equipment information.  
* Current status.  
* Maintenance schedules.  
* Related work orders.  
* Service history.  
* Edit, retire, or reactivate actions based on permissions.

### **Schedule Management**

* Schedule list.  
* Asset association.  
* Frequency selection.  
* Next due date.  
* Pause/resume actions.

### **Work-Order List**

* Work-order number.  
* Asset.  
* Type.  
* Assigned technician.  
* Priority.  
* Due date.  
* Status.  
* Filters for overdue and pending review.

### **Work-Order Details**

* Work instructions.  
* Asset information.  
* Assignment.  
* Progress notes.  
* Inspection checklist.  
* Submission action.  
* Review information.

### **User Management**

* User list.  
* Role.  
* Account status.  
* Location assignments.  
* Invitation or creation action.

### **Audit History**

* Actor.  
* Action.  
* Entity.  
* Timestamp.  
* Change summary.

## **12.3 UI States**

Every data-driven page should handle:

* Loading.  
* Empty results.  
* Successful operations.  
* Validation errors.  
* Permission errors.  
* Network failures.  
* Not-found records.

## **12.4 Navigation**

The navigation menu should adapt to the user's role.

Technicians should primarily see assigned work and their permitted asset details. Managers should see operational management pages. Admins should see organisation-wide administration.

---

# **13\. Security Requirements**

## **13.1 Authentication**

* Use Spring Security.  
* Hash passwords securely.  
* Protect session or token credentials.  
* Provide logout and credential expiry behaviour.  
* Do not expose password hashes.

The exact authentication mechanism (secure cookie session or token-based authentication) will be finalised during architecture approval.

## **13.2 Authorisation**

* Use role-based access control.  
* Add location-level access checks.  
* Apply organisation scoping to all tenant-owned data.  
* Enforce permissions in backend services, not only in the frontend.

## **13.3 Tenant Isolation**

Every business query must be scoped to the authenticated organisation.

A user must not access another organisation's:

* Locations.  
* Users.  
* Assets.  
* Schedules.  
* Work orders.  
* Inspections.  
* Audit records.

## **13.4 Input Validation**

Validate:

* Required fields.  
* Field lengths.  
* Dates.  
* IDs.  
* Enum values.  
* Cross-entity ownership.  
* Work-order state transitions.

## **13.5 Data Protection**

* HTTPS for public communication.  
* Secure password hashing.  
* Restricted database credentials.  
* No secrets committed to source control.  
* Avoid logging credentials or sensitive tokens.  
* Back up the database.  
* Restrict access to audit records.

## **13.6 Common Vulnerabilities**

The application should defend against:

* SQL injection.  
* Cross-site scripting.  
* Cross-site request forgery where applicable.  
* Broken access control.  
* Insecure direct object references.  
* Credential exposure.  
* Unrestricted API requests.  
* Mass assignment.  
* Insecure configuration.

---

# **14\. Testing Strategy**

## **14.1 Unit Testing**

Tools:

* JUnit 5\.  
* Mockito.

Test:

* Asset validation.  
* Role permissions.  
* Location permissions.  
* Schedule date calculations.  
* Duplicate occurrence prevention.  
* Work-order status transitions.  
* Inspection validation.  
* Approval and reopening rules.

## **14.2 Integration Testing**

Tools:

* Spring Boot Test.  
* Testcontainers where appropriate.

Test:

* Repository operations.  
* Foreign-key constraints.  
* Transactions.  
* Authentication.  
* Organisation isolation.  
* Scheduler and database interaction.

## **14.3 API Testing**

Test:

* Valid requests.  
* Invalid requests.  
* Missing fields.  
* Unauthenticated requests.  
* Unauthorised requests.  
* Duplicate records.  
* Invalid status transitions.  
* Cross-organisation access attempts.

## **14.4 Frontend Testing**

Tools:

* Vitest.  
* React Testing Library.

Test:

* Forms.  
* Navigation.  
* Validation.  
* Role-specific UI.  
* Loading and error states.  
* Work-order actions.  
* Dashboard filters.

## **14.5 End-to-End Testing**

Tool:

* Playwright.

Critical scenarios:

1. Register organisation.  
2. Create location.  
3. Create technician.  
4. Register asset.  
5. Create recurring schedule.  
6. Trigger due occurrence.  
7. Verify work order generation.  
8. Assign technician.  
9. Technician records work.  
10. Technician submits.  
11. Manager reviews.  
12. Manager approves.  
13. Asset history displays the completed work.

Additional scenarios:

* Manager returns work for correction.  
* Technician resubmits.  
* Manager reopens completed work.  
* Failed inspection creates a separate repair work order.  
* Retired asset stops generating future work.  
* Reactivated asset can be scheduled again.  
* User cannot access another organisation's records.

## **14.6 MCP Testing**

Verify:

* Tool discovery.  
* Valid tool inputs.  
* Invalid tool inputs.  
* Authenticated user identity.  
* Role restrictions.  
* Location restrictions.  
* Successful persistence.  
* Dashboard visibility of Claude-created records.  
* Audit logging.  
* No inference API calls from the application.

## **14.7 Performance Testing**

Recommended MVP checks:

* Dashboard response under expected concurrent usage.  
* Paginated asset and work-order retrieval.  
* Scheduler performance with a representative number of schedules.  
* Duplicate prevention under repeated scheduler execution.

## **14.8 Security Testing**

Verify:

* Authentication.  
* Role-based access.  
* Tenant isolation.  
* Location isolation.  
* Input validation.  
* API authorisation.  
* Secret management.  
* Common web vulnerability protections.

---

# **15\. Project Folder Structure**

Proposed repository:

```
assetproof/
│
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/assetproof/
│       │   │   ├── AssetProofApplication.java
│       │   │   ├── config/
│       │   │   ├── security/
│       │   │   ├── common/
│       │   │   ├── organisation/
│       │   │   ├── location/
│       │   │   ├── user/
│       │   │   ├── asset/
│       │   │   ├── maintenance/
│       │   │   ├── workorder/
│       │   │   ├── inspection/
│       │   │   ├── dashboard/
│       │   │   ├── audit/
│       │   │   └── mcp/
│       │   └── resources/
│       │       ├── application.yml
│       │       └── db/migration/
│       └── test/
│           └── java/com/assetproof/
│
├── frontend/
│   ├── package.json
│   ├── public/
│   └── src/
│       ├── app/
│       ├── components/
│       ├── pages/
│       ├── features/
│       │   ├── auth/
│       │   ├── dashboard/
│       │   ├── assets/
│       │   ├── schedules/
│       │   ├── workorders/
│       │   ├── inspections/
│       │   └── users/
│       ├── services/
│       ├── hooks/
│       ├── types/
│       └── utils/
│
├── docs/
│   ├── SRS.md
│   ├── README.md
│   ├── PROJECT_STRUCTURE.md
│   ├── API_DOCUMENTATION.md
│   ├── DATABASE_DESIGN.md
│   ├── IMPLEMENTATION_PLAN.md
│   ├── TESTING.md
│   └── CHANGELOG.md
│
├── .gitignore
└── README.md
```

## **Folder Responsibilities**

### **Backend**

* `config`: application configuration.  
* `security`: authentication and access control.  
* `common`: shared exceptions, responses, and utilities.  
* `organisation`: organisation functionality.  
* `location`: location functionality.  
* `user`: user and role management.  
* `asset`: asset management.  
* `maintenance`: schedules and scheduler.  
* `workorder`: work-order operations.  
* `inspection`: checklist and inspection results.  
* `dashboard`: summary and dashboard services.  
* `audit`: audit logging.  
* `mcp`: MCP server and tool definitions.  
* `db/migration`: database migration scripts.

### **Frontend**

* `app`: application setup and routing.  
* `components`: shared UI components.  
* `pages`: page-level screens.  
* `features`: business-specific UI modules.  
* `services`: REST API clients.  
* `hooks`: reusable React hooks.  
* `types`: shared TypeScript types.  
* `utils`: frontend utilities.

The structure should remain simple. New folders should be added only when the codebase needs them.

---

# **16\. Implementation Roadmap**

Implementation will happen phase by phase. Each phase must be reviewed and approved before the next begins.

## **Phase 1: Project Initialization and Environment Setup**

**Objective:** Establish the development environment.

Tasks:

* P1-001: Create repository structure.  
* P1-002: Configure Spring Boot project.  
* P1-003: Configure React project.  
* P1-004: Configure environment files.  
* P1-005: Establish frontend/backend local communication.  
* P1-006: Add basic health endpoint.

Expected output:

* Backend starts.  
* Frontend starts.  
* Health endpoint responds.

Testing:

* Verify application startup.  
* Verify frontend loading.  
* Verify backend health endpoint.

Completion criteria:

* Both applications run locally.  
* Environment configuration works.  
* No secrets are committed.

## **Phase 2: Database Design and Configuration**

**Objective:** Create the persistent data model.

Tasks:

* P2-001: Configure PostgreSQL.  
* P2-002: Configure database connectivity.  
* P2-003: Add Flyway migrations.  
* P2-004: Create organisation and user tables.  
* P2-005: Create location and user-location tables.  
* P2-006: Create asset and maintenance tables.  
* P2-007: Create work-order and inspection tables.  
* P2-008: Create review and audit tables.  
* P2-009: Add constraints and indexes.

Expected output:

* Database schema is available.  
* Relationships and constraints work.

Testing:

* Verify migrations.  
* Test foreign keys.  
* Test uniqueness constraints.  
* Test invalid relationships.

## **Phase 3: Authentication, Organisation, and User Management**

**Objective:** Establish secure organisation-based access.

Tasks:

* P3-001: Implement registration.  
* P3-002: Implement login and logout.  
* P3-003: Implement authentication security.  
* P3-004: Implement organisation scoping.  
* P3-005: Implement location management.  
* P3-006: Implement user creation/invitation.  
* P3-007: Implement role permissions.  
* P3-008: Implement location assignments.

Expected output:

* Users can authenticate.  
* Organisation and location access are enforced.

Testing:

* Registration and login tests.  
* Role permission tests.  
* Cross-organisation access tests.  
* Location isolation tests.

## **Phase 4: Asset Management**

**Objective:** Implement the equipment register.

Tasks:

* P4-001: Create asset entity and repository.  
* P4-002: Implement asset creation.  
* P4-003: Implement asset listing and search.  
* P4-004: Implement asset updates.  
* P4-005: Implement deactivation and retirement.  
* P4-006: Implement reactivation.  
* P4-007: Implement asset UI pages.

Expected output:

* Users can manage assets through the dashboard and APIs.

Testing:

* Duplicate asset code tests.  
* Organisation/location validation.  
* Asset status tests.  
* Historical reference tests.

## **Phase 5: Maintenance Scheduling**

**Objective:** Configure recurring maintenance.

Tasks:

* P5-001: Implement schedule entity.  
* P5-002: Implement schedule creation.  
* P5-003: Implement frequency calculations.  
* P5-004: Implement next due date calculation.  
* P5-005: Implement pause and resume.  
* P5-006: Implement retired-asset schedule handling.  
* P5-007: Implement schedule UI.

Expected output:

* Recurring schedules can be configured and managed.

Testing:

* Daily recurrence.  
* Weekly recurrence.  
* Monthly recurrence.  
* Custom-day recurrence.  
* Paused schedule tests.  
* Time-zone and date-boundary tests.

## **Phase 6: Work Orders and Automatic Generation**

**Objective:** Implement the maintenance workflow.

Tasks:

* P6-001: Implement work-order entity.  
* P6-002: Implement manual work-order creation.  
* P6-003: Implement assignment.  
* P6-004: Implement work-order listing and filters.  
* P6-005: Implement scheduler.  
* P6-006: Implement scheduled occurrence tracking.  
* P6-007: Implement duplicate prevention.  
* P6-008: Implement overdue calculation.  
* P6-009: Implement work-order status transitions.

Expected output:

* Work orders can be created, assigned, and generated from schedules.

Testing:

* Scheduler tests.  
* Duplicate generation tests.  
* Overdue tests.  
* Status transition tests.  
* Assignment permission tests.

## **Phase 7: Inspections, Submission, and Review**

**Objective:** Complete the technician-to-manager workflow.

Tasks:

* P7-001: Implement inspection checklist.  
* P7-002: Implement inspection results.  
* P7-003: Implement failed inspection recording.  
* P7-004: Implement separate repair work orders.  
* P7-005: Implement technician completion submission.  
* P7-006: Implement manager review.  
* P7-007: Implement return-for-correction.  
* P7-008: Implement reopening.  
* P7-009: Implement review history.

Expected output:

* Technician can submit work.  
* Manager can approve or return work.  
* Inspection failures can lead to tracked repairs.

Testing:

* Required checklist validation.  
* Failed inspection persistence.  
* Submission validation.  
* Approval and return tests.  
* Reopening audit tests.

## **Phase 8: Dashboard, History, and Audit**

**Objective:** Provide operational visibility.

Tasks:

* P8-001: Implement dashboard summary APIs.  
* P8-002: Implement due and overdue views.  
* P8-003: Implement pending review view.  
* P8-004: Implement asset history.  
* P8-005: Implement audit event recording.  
* P8-006: Implement dashboard UI.  
* P8-007: Implement history and audit UI.

Expected output:

* Users can monitor permitted operations and review history.

Testing:

* Dashboard count correctness.  
* Role-specific visibility.  
* History completeness.  
* Audit event verification.

## **Phase 9: MCP Integration**

**Objective:** Enable Claude to operate AssetProof.

Tasks:

* P9-001: Select and configure Java-compatible MCP SDK.  
* P9-002: Implement MCP authentication/context.  
* P9-003: Implement asset tools.  
* P9-004: Implement schedule tools.  
* P9-005: Implement work-order tools.  
* P9-006: Implement inspection and review tools.  
* P9-007: Implement history and dashboard retrieval tools.  
* P9-008: Verify permissions and audit logging.  
* P9-009: Test Claude-created records in dashboard.

Expected output:

* Claude can perform real authorised business operations.

Testing:

* Tool discovery.  
* Tool input validation.  
* Permission enforcement.  
* Data persistence.  
* Dashboard visibility.  
* No AI inference calls from the backend.

## **Phase 10: Security, Integration, and Quality Assurance**

**Objective:** Verify the complete application.

Tasks:

* P10-001: Run backend unit tests.  
* P10-002: Run integration tests.  
* P10-003: Run frontend tests.  
* P10-004: Run end-to-end workflow tests.  
* P10-005: Run tenant isolation tests.  
* P10-006: Run security checks.  
* P10-007: Run performance checks.  
* P10-008: Fix identified defects.  
* P10-009: Review logs and error handling.

Expected output:

* MVP passes critical end-to-end and security tests.

## **Phase 11: Deployment and Documentation**

**Objective:** Publish the working application.

Tasks:

* P11-001: Select hosting provider.  
* P11-002: Configure production database.  
* P11-003: Configure backend deployment.  
* P11-004: Configure frontend deployment.  
* P11-005: Configure HTTPS and domain.  
* P11-006: Configure MCP endpoint.  
* P11-007: Configure environment secrets.  
* P11-008: Verify public access.  
* P11-009: Complete project documentation.  
* P11-010: Prepare demonstration workflow.

Expected output:

* Publicly accessible application.  
* Working Claude integration.  
* Complete project documentation.

Testing:

* Production login.  
* Production API.  
* Production database.  
* MCP connection.  
* Complete demo workflow.

---

# **17\. Phase Completion and Approval Process**

After every phase:

1. Implement only the approved phase tasks.  
2. Review code against the SRS.  
3. Execute the relevant tests.  
4. Record files created and modified.  
5. Report tests passed and failed.  
6. Identify defects and remaining issues.  
7. Fix issues before considering the phase complete.  
8. Present a phase completion report.  
9. Wait for explicit user approval before proceeding.

A task must not be marked Completed unless it has been verified.

Task statuses:

* Not Started.  
* In Progress.  
* Completed.  
* Blocked.

The approved SRS remains the primary source of truth. Any proposed requirement or technology change must be explained and approved before adoption.

---

# **18\. Project Documentation**

Maintain these documents:

| Document | Purpose |
| ----- | ----- |
| SRS.md | Approved software requirements |
| README.md | Project overview and setup |
| PROJECT\_STRUCTURE.md | Folder and module explanation |
| API\_DOCUMENTATION.md | REST API contracts |
| DATABASE\_DESIGN.md | Database schema and relationships |
| IMPLEMENTATION\_PLAN.md | Phase-wise tasks |
| TESTING.md | Test cases and results |
| CHANGELOG.md | Record of approved changes |

Update the documents when the implementation changes.

---

# **19\. Final MVP Acceptance Criteria**

The MVP is acceptable when all the following conditions are met:

1. An organisation can register itself.  
2. Its initial Admin can log in.  
3. Admin can create multiple locations.  
4. Admin can create users and assign roles.  
5. Managers can access only assigned locations.  
6. Technicians can be assigned to multiple authorised locations.  
7. Assets can be registered and managed.  
8. Maintenance schedules support the approved recurrence options.  
9. Due occurrences automatically generate work orders.  
10. Repeated scheduler runs do not create duplicate work for the same occurrence.  
11. Missed work remains visible as overdue.  
12. Managers can assign work to technicians.  
13. Technicians can perform and submit work.  
14. Inspections support pass, fail, and not-applicable results.  
15. Failed inspections remain recorded.  
16. Managers can create separate repair work orders.  
17. Managers can approve or return submissions.  
18. Authorised Managers and Admins can reopen completed work.  
19. Retired assets preserve history and stop future schedule generation.  
20. Dashboard displays operational information based on permissions.  
21. Asset history is preserved.  
22. Important operations are audited.  
23. Claude can create and retrieve actual AssetProof records through MCP.  
24. Claude-created records are visible and editable in the web dashboard.  
25. Dashboard-created records are available through authorised MCP tools.  
26. Organisation and location isolation are enforced.  
27. The application is publicly accessible over HTTPS.  
28. No AI inference API calls or provider keys are used by AssetProof.  
29. Critical automated tests pass.  
30. Documentation and deployment instructions are complete.

---

# **20\. Future Scope**

Potential future capabilities, not part of the MVP:

* QR-code-based asset lookup.  
* Photo and document attachments.  
* Email and SMS notifications.  
* Vendor and service-provider management.  
* Maintenance cost tracking.  
* Spare-parts inventory.  
* Advanced inspection templates.  
* PDF maintenance reports.  
* Mobile application.  
* Multi-language interface.  
* Advanced operational analytics.  
* IoT monitoring.  
* Predictive maintenance.  
* Integration with accounting and facility-management platforms.

These features should be considered only after the core workflow is stable and customer feedback supports them.

---

# **21\. Open Technical Choices Before Implementation**

The following are not unresolved business-rule decisions. They are technical choices that should be confirmed during architecture review:

1. **Authentication transport:** Secure cookie session or token-based authentication.  
2. **MCP transport and SDK:** Select the compatible Java MCP SDK and supported connection method.  
3. **Hosting provider:** Choose a suitable frontend, backend, and PostgreSQL hosting arrangement.  
4. **Invitation delivery:** Decide whether MVP invitations use email delivery or an Admin-created temporary account flow.  
5. **Scheduler execution:** Select the Spring scheduling mechanism and production-safe coordination strategy.  
6. **Backup policy:** Select backup frequency and retention based on hosting capability.

No technology or provider should be treated as final until reviewed.

# **22\. Approval Status**

**Document:** AssetProof SRS v1.0  
**Status:** Submitted for review  
**Implementation status:** Not started  
**Code status:** No code written as part of this SRS  
**Testing status:** Not applicable yet

The SRS becomes the implementation source of truth only after explicit user approval.

**Next milestone:** Review and approve the SRS and implementation roadmap before Phase 1 begins.

