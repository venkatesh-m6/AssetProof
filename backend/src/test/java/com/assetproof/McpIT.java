package com.assetproof;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MCP integration tests (SRS 14.6): discovery, authentication, permissions,
 * persistence,
 * dashboard visibility of Claude-created records and audit logging.
 */
class McpIT extends IntegrationTestBase {

        private int nextId = 1;

        private Response rpc(String token, String method, Object params) throws Exception {
                Map<String, Object> body = new java.util.LinkedHashMap<>();
                body.put("jsonrpc", "2.0");
                body.put("id", nextId++);
                body.put("method", method);
                if (params != null)
                        body.put("params", params);
                return call(MockMvcRequestBuilders.post("/mcp")
                                .header("Accept", "application/json, text/event-stream"), token, body);
        }

        private JsonNode tool(String token, String name, Map<String, Object> args) throws Exception {
                Response r = rpc(token, "tools/call", Map.of("name", name, "arguments", args));
                assertEquals(200, r.status(), r.body().toString());
                return r.body().path("result");
        }

        private String mcpToken(String webToken) throws Exception {
                return postJson("/api/v1/auth/mcp-token", webToken, null).data().path("token").asText();
        }

        @Test
        void requiresAuthentication() throws Exception {
                Response r = rpc(null, "tools/list", null);
                assertEquals(401, r.status());
        }

        @Test
        void discoveryListsRequiredTools() throws Exception {
                Org org = registerOrg();
                String token = mcpToken(org.token());
                Response init = rpc(token, "initialize", Map.of("protocolVersion", "2025-06-18",
                                "capabilities", Map.of(), "clientInfo", Map.of("name", "test", "version", "1")));
                assertEquals("2025-06-18", init.body().path("result").path("protocolVersion").asText());
                assertEquals("assetproof", init.body().path("result").path("serverInfo").path("name").asText());

                // notifications are accepted without a body
                Response notification = call(
                                MockMvcRequestBuilders.post("/mcp"),
                                token, Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));
                assertEquals(202, notification.status());

                List<String> names = new ArrayList<>();
                rpc(token, "tools/list", null).body().path("result").path("tools")
                                .forEach(t -> names.add(t.path("name").asText()));
                assertTrue(names.containsAll(List.of("create_asset", "get_asset", "list_assets", "update_asset",
                                "create_maintenance_schedule", "list_due_work", "list_overdue_work",
                                "create_work_order",
                                "assign_work_order", "update_work_order", "submit_work_order", "review_work_order",
                                "get_asset_history")), names.toString());

                assertEquals(-32601, rpc(token, "no/such/method", null).body().path("error").path("code").asInt());
                assertEquals(-32602, rpc(token, "tools/call", Map.of("name", "nope")).body().path("error").path("code")
                                .asInt());
        }

        @Test
        void claudeCreatedRecordsAreVisibleInDashboardAndAudited() throws Exception {
                Org org = registerOrg();
                UUID loc = createLocation(org.token(), "Campus");
                String token = mcpToken(org.token());

                JsonNode created = tool(token, "create_asset", Map.of("name", "Chiller", "assetCode", "CH-1",
                                "category", "HVAC", "locationId", loc.toString()));
                assertFalse(created.path("isError").asBoolean(), created.toString());
                String assetId = created.path("structuredContent").path("data").path("id").asText();

                // Visible and editable through the REST API used by the dashboard
                assertEquals("Chiller", getJson("/api/v1/assets/" + assetId, org.token()).data().path("name").asText());
                Response edited = putJson("/api/v1/assets/" + assetId, org.token(), Map.of("locationId", loc,
                                "assetCode", "CH-1", "name", "Main chiller", "category", "HVAC"));
                assertEquals(200, edited.status());

                // Dashboard edit is visible to later MCP retrieval
                JsonNode fetched = tool(token, "get_asset", Map.of("assetId", assetId));
                assertEquals("Main chiller", fetched.path("structuredContent").path("data").path("name").asText());

                // Partial update through MCP
                JsonNode updated = tool(token, "update_asset", Map.of("assetId", assetId, "manufacturer", "Carrier"));
                assertEquals("Carrier", updated.path("structuredContent").path("data").path("manufacturer").asText());
                assertEquals("Main chiller", updated.path("structuredContent").path("data").path("name").asText());

                // Work order through MCP
                JsonNode wo = tool(token, "create_work_order",
                                Map.of("assetId", assetId, "workType", "CORRECTIVE_MAINTENANCE",
                                                "title", "Fix leak", "priority", "HIGH", "dueDate",
                                                today().minusDays(1).toString()));
                assertFalse(wo.path("isError").asBoolean(), wo.toString());
                JsonNode overdue = tool(token, "list_overdue_work", Map.of());
                assertEquals(1, overdue.path("structuredContent").path("data").path("totalItems").asInt());

                // Audit trail marks MCP-originated operations
                JsonNode audit = getJson("/api/v1/audit-logs?channel=MCP&size=50", org.token()).data().path("items");
                List<String> actions = new ArrayList<>();
                audit.forEach(a -> actions.add(a.path("action").asText()));
                assertTrue(actions.containsAll(List.of("ASSET_CREATED", "ASSET_UPDATED", "WORK_ORDER_CREATED")),
                                actions.toString());

                JsonNode history = tool(token, "get_asset_history", Map.of("assetId", assetId));
                assertTrue(history.path("structuredContent").path("data").path("totalItems").asInt() >= 3);
        }

        @Test
        void mcpEnforcesSamePermissionsAndValidation() throws Exception {
                Org org = registerOrg();
                UUID loc = createLocation(org.token(), "Hotel");
                String techWeb = createUserAndLogin(org.token(), "TECHNICIAN", loc);
                String techMcp = mcpToken(techWeb);

                JsonNode denied = tool(techMcp, "create_asset", Map.of("name", "X", "assetCode", "X-1", "category", "C",
                                "locationId", loc.toString()));
                assertTrue(denied.path("isError").asBoolean());
                assertEquals("FORBIDDEN", denied.path("structuredContent").path("error").path("code").asText());

                String adminMcp = mcpToken(org.token());
                JsonNode invalid = tool(adminMcp, "create_asset", Map.of("name", "X", "category", "C",
                                "locationId", loc.toString()));
                assertTrue(invalid.path("isError").asBoolean());

                // An organisation ID in the arguments is not accepted as authority
                Org other = registerOrg();
                UUID otherLoc = createLocation(other.token(), "Other");
                JsonNode crossOrg = tool(adminMcp, "create_asset",
                                Map.of("name", "X", "assetCode", "X-9", "category", "C",
                                                "locationId", otherLoc.toString()));
                assertTrue(crossOrg.path("isError").asBoolean());

                // MCP tokens are not accepted by the REST API
                assertEquals(401, getJson("/api/v1/assets", adminMcp).status());

                // Revoked MCP tokens stop working
                postJson("/api/v1/auth/mcp-token/revoke", org.token(), null);
                assertEquals(401, rpc(adminMcp, "tools/list", null).status());
        }
}
