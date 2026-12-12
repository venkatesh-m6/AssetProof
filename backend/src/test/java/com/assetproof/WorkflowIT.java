package com.assetproof;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end API tests of the critical workflow and its business rules (SRS 14.2, 14.3, 14.5).
 */
class WorkflowIT extends IntegrationTestBase {

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void criticalWorkflowFromScheduleToHistory() throws Exception {
        Org org = registerOrg();
        UUID campus = createLocation(org.token(), "Main campus");
        String managerToken = createUserAndLogin(org.token(), "MANAGER", campus);
        String techToken = createUserAndLogin(org.token(), "TECHNICIAN", campus);
        UUID techId = userId(techToken);
        UUID asset = createAsset(managerToken, campus, "GEN-001");

        // Schedule starting today -> due now
        Response schedule = postJson("/api/v1/schedules", managerToken, Map.of("assetId", asset,
                "name", "Weekly generator service", "frequencyType", "WEEKLY", "intervalValue", 1,
                "startDate", today().toString()));
        assertEquals(201, schedule.status(), schedule.body().toString());
        assertEquals(today().toString(), schedule.data().path("nextDueDate").asText());

        // Trigger the due occurrence twice: exactly one work order
        Response run1 = postJson("/api/v1/schedules/run-generation", org.token(), null);
        Response run2 = postJson("/api/v1/schedules/run-generation", org.token(), null);
        assertEquals(1, run1.data().path("workOrdersCreated").asInt());
        assertEquals(0, run2.data().path("workOrdersCreated").asInt());
        JsonNode list = getJson("/api/v1/work-orders?assetId=" + asset, managerToken).data();
        assertEquals(1, list.path("totalItems").asInt());
        JsonNode generated = list.path("items").get(0);
        assertEquals("SCHEDULED", generated.path("source").asText());
        assertEquals("OPEN", generated.path("status").asText());
        assertEquals(today().plusWeeks(1).toString(),
                getJson("/api/v1/schedules/" + schedule.data().path("id").asText(), managerToken)
                        .data().path("nextDueDate").asText());
        String woId = generated.path("id").asText();

        // Technician cannot see unassigned work
        assertEquals(403, getJson("/api/v1/work-orders/" + woId, techToken).status());

        // Assign, start, submit
        assertEquals("ASSIGNED", postJson("/api/v1/work-orders/" + woId + "/assign", managerToken,
                Map.of("technicianId", techId)).data().path("status").asText());
        assertEquals("IN_PROGRESS", postJson("/api/v1/work-orders/" + woId + "/start", techToken, null)
                .data().path("status").asText());
        assertEquals(201, postJson("/api/v1/work-orders/" + woId + "/notes", techToken,
                Map.of("note", "Oil level checked")).status());
        Response noNotes = postJson("/api/v1/work-orders/" + woId + "/submit", techToken, Map.of("completionNotes", ""));
        assertEquals(400, noNotes.status());
        Response submitted = postJson("/api/v1/work-orders/" + woId + "/submit", techToken,
                Map.of("completionNotes", "Serviced, oil and filter replaced"));
        assertEquals("SUBMITTED", submitted.data().path("status").asText());

        // Technician cannot approve their own work
        assertEquals(403, postJson("/api/v1/work-orders/" + woId + "/review", techToken,
                Map.of("decision", "APPROVE")).status());

        // Return requires a reason, then return, resubmit, approve
        assertEquals(422, postJson("/api/v1/work-orders/" + woId + "/review", managerToken,
                Map.of("decision", "RETURN")).status());
        assertEquals("IN_PROGRESS", postJson("/api/v1/work-orders/" + woId + "/review", managerToken,
                Map.of("decision", "RETURN", "comments", "Add the filter part number")).data().path("status").asText());
        postJson("/api/v1/work-orders/" + woId + "/submit", techToken,
                Map.of("completionNotes", "Filter part FX-200 fitted"));
        assertEquals("COMPLETED", postJson("/api/v1/work-orders/" + woId + "/review", managerToken,
                Map.of("decision", "APPROVE")).data().path("status").asText());

        // Reopen keeps the earlier review history
        assertEquals("IN_PROGRESS", postJson("/api/v1/work-orders/" + woId + "/reopen", managerToken,
                Map.of("reason", "Generator tripped again")).data().path("status").asText());
        JsonNode detail = getJson("/api/v1/work-orders/" + woId, managerToken).data();
        assertEquals(3, detail.path("reviews").size());
        assertEquals(2, detail.path("submissions").size());
        assertEquals(1, detail.path("workOrder").path("reopenCount").asInt());

        // Asset history shows the workflow
        JsonNode history = getJson("/api/v1/assets/" + asset + "/history?size=100", managerToken).data().path("items");
        List<String> actions = new ArrayList<>();
        history.forEach(h -> actions.add(h.path("action").asText()));
        for (String expected : List.of("ASSET_CREATED", "SCHEDULE_CREATED", "WORK_ORDER_GENERATED",
                "WORK_ORDER_ASSIGNED", "WORK_ORDER_SUBMITTED", "WORK_ORDER_RETURNED", "WORK_ORDER_APPROVED",
                "WORK_ORDER_REOPENED")) {
            assertTrue(actions.contains(expected), "history should contain " + expected + " but was " + actions);
        }
    }

    @Test
    void failedInspectionLeadsToSeparateRepair() throws Exception {
        Org org = registerOrg();
        UUID loc = createLocation(org.token(), "Gym");
        String techToken = createUserAndLogin(org.token(), "TECHNICIAN", loc);
        UUID techId = userId(techToken);
        UUID asset = createAsset(org.token(), loc, "TRD-01");

        Response created = postJson("/api/v1/work-orders", org.token(), Map.of("assetId", asset,
                "workType", "INSPECTION", "title", "Treadmill safety inspection", "priority", "HIGH",
                "dueDate", today().toString(), "assignedTo", techId,
                "checklistItems", List.of(Map.of("description", "Emergency stop works"),
                        Map.of("description", "Belt alignment"), Map.of("description", "Paint", "required", false))));
        assertEquals(201, created.status(), created.body().toString());
        String id = created.data().path("id").asText();
        postJson("/api/v1/work-orders/" + id + "/start", techToken, null);
        JsonNode checklist = getJson("/api/v1/work-orders/" + id + "/checklist", techToken).data();
        String stopItem = checklist.get(0).path("id").asText();
        String beltItem = checklist.get(1).path("id").asText();

        // Required items cannot be skipped
        Response incomplete = postJson("/api/v1/work-orders/" + id + "/submit", techToken, Map.of(
                "completionNotes", "Done", "checklistResults",
                List.of(Map.of("checklistItemId", stopItem, "result", "PASS"))));
        assertEquals(422, incomplete.status());

        // A FAIL needs a note
        Response failNoNote = putJson("/api/v1/work-orders/" + id + "/inspection-results", techToken, Map.of(
                "results", List.of(Map.of("checklistItemId", beltItem, "result", "FAIL"))));
        assertEquals(422, failNoNote.status());

        Response submitted = postJson("/api/v1/work-orders/" + id + "/submit", techToken, Map.of(
                "completionNotes", "Belt misaligned", "checklistResults", List.of(
                        Map.of("checklistItemId", stopItem, "result", "PASS"),
                        Map.of("checklistItemId", beltItem, "result", "FAIL", "notes", "Belt drifts left"))));
        assertEquals("SUBMITTED", submitted.data().path("status").asText(), submitted.body().toString());
        assertEquals("FAILED", submitted.data().path("inspectionOutcome").asText());

        // Approval does not turn the failure into a pass
        JsonNode approved = postJson("/api/v1/work-orders/" + id + "/review", org.token(),
                Map.of("decision", "APPROVE")).data();
        assertEquals("FAILED", approved.path("inspectionOutcome").asText());

        Response repair = postJson("/api/v1/work-orders/" + id + "/repair-work-order", org.token(), Map.of());
        assertEquals(201, repair.status(), repair.body().toString());
        assertEquals("REPAIR", repair.data().path("workType").asText());
        assertEquals(id, repair.data().path("originWorkOrderId").asText());
        JsonNode detail = getJson("/api/v1/work-orders/" + id, org.token()).data();
        assertEquals(1, detail.path("repairWorkOrders").size());
        assertEquals("FAIL", detail.path("checklist").get(1).path("result").asText());
    }

    @Test
    void retiredAssetStopsGenerationAndReactivatedAssetCanBeScheduledAgain() throws Exception {
        Org org = registerOrg();
        UUID loc = createLocation(org.token(), "Hotel");
        UUID asset = createAsset(org.token(), loc, "LIFT-1");
        Response schedule = postJson("/api/v1/schedules", org.token(), Map.of("assetId", asset, "name", "Lift check",
                "frequencyType", "DAILY", "startDate", today().toString()));
        String scheduleId = schedule.data().path("id").asText();

        Response retired = patchJson("/api/v1/assets/" + asset + "/status", org.token(),
                Map.of("status", "RETIRED", "reason", "Replaced"));
        assertEquals("RETIRED", retired.data().path("status").asText());
        assertEquals("PAUSED", getJson("/api/v1/schedules/" + scheduleId, org.token()).data().path("status").asText());
        assertEquals(0, postJson("/api/v1/schedules/run-generation", org.token(), null)
                .data().path("workOrdersCreated").asInt());
        assertEquals(422, postJson("/api/v1/schedules/" + scheduleId + "/resume", org.token(), null).status());

        patchJson("/api/v1/assets/" + asset + "/status", org.token(), Map.of("status", "ACTIVE"));
        assertEquals("ACTIVE", postJson("/api/v1/schedules/" + scheduleId + "/resume", org.token(), null)
                .data().path("status").asText());
        assertEquals(1, postJson("/api/v1/schedules/run-generation", org.token(), null)
                .data().path("workOrdersCreated").asInt());
        JsonNode history = getJson("/api/v1/assets/" + asset + "/history?size=50", org.token()).data().path("items");
        List<String> actions = new ArrayList<>();
        history.forEach(h -> actions.add(h.path("action").asText()));
        assertTrue(actions.containsAll(List.of("ASSET_RETIRED", "ASSET_REACTIVATED", "SCHEDULE_PAUSED",
                "SCHEDULE_RESUMED")), actions.toString());
    }

    @Test
    void outstandingOverdueWorkIsNotDuplicated() throws Exception {
        Org org = registerOrg();
        UUID loc = createLocation(org.token(), "School");
        UUID asset = createAsset(org.token(), loc, "PUMP-1");
        postJson("/api/v1/schedules", org.token(), Map.of("assetId", asset, "name", "Daily pump check",
                "frequencyType", "DAILY", "startDate", today().minusDays(5).toString()));
        assertEquals(1, postJson("/api/v1/schedules/run-generation", org.token(), null)
                .data().path("workOrdersCreated").asInt());
        // Simulate the next occurrence passing while the original work is still outstanding:
        // the original overdue work order remains and no new one is generated (BR-011).
        jdbc.update("update maintenance_schedules set next_due_date = ? where asset_id = ?",
                java.sql.Date.valueOf(today().minusDays(1)), asset);
        for (int i = 0; i < 3; i++) {
            assertEquals(0, postJson("/api/v1/schedules/run-generation", org.token(), null)
                    .data().path("workOrdersCreated").asInt());
        }
        assertEquals(1, getJson("/api/v1/work-orders?assetId=" + asset, org.token()).data().path("totalItems").asInt());
    }

    @Test
    void organisationAndLocationIsolation() throws Exception {
        Org a = registerOrg();
        Org b = registerOrg();
        UUID locA = createLocation(a.token(), "A site");
        UUID locA2 = createLocation(a.token(), "A second site");
        UUID assetA = createAsset(a.token(), locA, "X-1");
        UUID assetA2 = createAsset(a.token(), locA2, "X-2");

        // Another organisation sees nothing
        assertEquals(404, getJson("/api/v1/assets/" + assetA, b.token()).status());
        assertEquals(0, getJson("/api/v1/assets", b.token()).data().path("totalItems").asInt());
        assertEquals(404, postJson("/api/v1/assets", b.token(), Map.of("locationId", locA, "assetCode", "Z",
                "name", "Z", "category", "Z")).status());

        // Manager limited to assigned locations
        String manager = createUserAndLogin(a.token(), "MANAGER", locA);
        assertEquals(200, getJson("/api/v1/assets/" + assetA, manager).status());
        assertEquals(403, getJson("/api/v1/assets/" + assetA2, manager).status());
        assertEquals(1, getJson("/api/v1/assets", manager).data().path("totalItems").asInt());
        assertEquals(403, postJson("/api/v1/locations", manager, Map.of("name", "New", "country", "India")).status());

        // Viewer is read-only
        String viewer = createUserAndLogin(a.token(), "VIEWER", locA);
        assertEquals(200, getJson("/api/v1/dashboard/summary", viewer).status());
        assertEquals(403, postJson("/api/v1/assets", viewer, Map.of("locationId", locA, "assetCode", "V",
                "name", "V", "category", "V")).status());

        // Duplicate asset codes rejected within an organisation, allowed across organisations
        assertEquals(409, postJson("/api/v1/assets", a.token(), Map.of("locationId", locA, "assetCode", "X-1",
                "name", "Dup", "category", "Power")).status());
        UUID locB = createLocation(b.token(), "B site");
        createAsset(b.token(), locB, "X-1");
    }

    @Test
    void authenticationRules() throws Exception {
        Org org = registerOrg();
        assertEquals(401, getJson("/api/v1/assets", null).status());
        assertEquals(401, getJson("/api/v1/assets", "garbage").status());
        assertEquals(401, postJson("/api/v1/auth/login", null, Map.of("email", "nobody@example.com",
                "password", "Wrong1234")).status());

        // Temporary password must be changed before anything else
        UUID loc = createLocation(org.token(), "Site");
        String email = unique("tech") + "@example.com";
        Response created = postJson("/api/v1/users", org.token(), Map.of("fullName", "Tina Tech", "email", email,
                "role", "TECHNICIAN", "locationIds", List.of(loc)));
        String temp = created.data().path("temporaryPassword").asText();
        assertTrue(created.data().path("user").path("mustChangePassword").asBoolean());
        String tempToken = postJson("/api/v1/auth/login", null, Map.of("email", email, "password", temp))
                .data().path("token").asText();
        Response blocked = getJson("/api/v1/work-orders", tempToken);
        assertEquals(403, blocked.status());
        assertEquals("PASSWORD_CHANGE_REQUIRED", blocked.errorCode());
        assertEquals(200, getJson("/api/v1/auth/me", tempToken).status());
        Response changed = postJson("/api/v1/auth/change-password", tempToken,
                Map.of("currentPassword", temp, "newPassword", "MyOwn12345"));
        String newToken = changed.data().path("token").asText();
        assertEquals(200, getJson("/api/v1/work-orders", newToken).status());
        assertEquals(401, getJson("/api/v1/work-orders", tempToken).status(), "old token revoked");

        // Logout revokes the token
        postJson("/api/v1/auth/logout", newToken, null);
        assertEquals(401, getJson("/api/v1/work-orders", newToken).status());

        // Deactivated users cannot authenticate, but history keeps them
        UUID techId = UUID.fromString(created.data().path("user").path("id").asText());
        patchJson("/api/v1/users/" + techId + "/status", org.token(), Map.of("status", "DEACTIVATED"));
        assertEquals(401, postJson("/api/v1/auth/login", null, Map.of("email", email, "password", "MyOwn12345")).status());
        JsonNode audit = getJson("/api/v1/audit-logs?entityId=" + techId, org.token()).data().path("items");
        assertFalse(audit.isEmpty());
    }
}
