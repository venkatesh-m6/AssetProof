package com.assetproof.mcp;

import com.assetproof.common.ApiException;
import com.assetproof.security.AuthenticatedUser;
import com.assetproof.security.CurrentUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Remote MCP endpoint using the Streamable HTTP transport (JSON responses, stateless).
 *
 * <p>Claude sends JSON-RPC 2.0 messages with HTTP POST to {@code /mcp}, authenticated with a
 * Bearer JWT (an MCP token from Settings, or a web access token). Supported methods:
 * {@code initialize}, {@code notifications/initialized}, {@code ping}, {@code tools/list} and
 * {@code tools/call}. The server never streams, so GET returns 405 as the transport allows.
 *
 * <p>AssetProof performs no AI inference (BR-024): this endpoint only executes deterministic
 * business operations requested by the external Claude client.
 */
@RestController
public class McpController {

    static final List<String> SUPPORTED_PROTOCOL_VERSIONS = List.of("2025-11-25", "2025-06-18", "2025-03-26",
            "2024-11-05");
    static final String SERVER_INSTRUCTIONS = """
            AssetProof manages equipment maintenance and inspections. All actions run as the signed-in user, \
            with their role and location permissions. Use list_locations, list_assets and list_technicians to \
            find IDs before creating or assigning records. Dates use YYYY-MM-DD. Work-order lifecycle: \
            OPEN -> ASSIGNED -> IN_PROGRESS -> SUBMITTED -> COMPLETED; managers approve or return submitted work.""";

    private static final Logger log = LoggerFactory.getLogger(McpController.class);

    private final McpToolRegistry registry;
    private final ObjectMapper mapper;
    private final TransactionTemplate tx;

    public McpController(McpToolRegistry registry, ObjectMapper mapper, PlatformTransactionManager transactionManager) {
        this.registry = registry;
        this.mapper = mapper;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @PostMapping(path = "/mcp", consumes = MediaType.ALL_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<JsonNode> handle(@RequestBody(required = false) String body) {
        JsonNode message;
        try {
            message = body == null || body.isBlank() ? null : mapper.readTree(body);
        } catch (Exception e) {
            return ResponseEntity.ok(error(null, -32700, "Parse error"));
        }
        if (message == null) {
            return ResponseEntity.ok(error(null, -32600, "Invalid Request"));
        }
        if (message.isArray()) {
            ArrayNode responses = mapper.createArrayNode();
            for (JsonNode m : message) {
                JsonNode r = dispatch(m);
                if (r != null) responses.add(r);
            }
            return responses.isEmpty() ? ResponseEntity.accepted().build() : ResponseEntity.ok(responses);
        }
        JsonNode response = dispatch(message);
        // Notifications and client responses get 202 Accepted with no body.
        return response == null ? ResponseEntity.accepted().build() : ResponseEntity.ok(response);
    }

    @GetMapping("/mcp")
    public ResponseEntity<Void> stream() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).header("Allow", "POST").build();
    }

    @DeleteMapping("/mcp")
    public ResponseEntity<Void> endSession() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).header("Allow", "POST").build();
    }

    JsonNode dispatch(JsonNode message) {
        if (!message.isObject() || !"2.0".equals(message.path("jsonrpc").asText())) {
            return error(message.get("id"), -32600, "Invalid Request");
        }
        JsonNode id = message.get("id");
        String method = message.path("method").asText(null);
        if (method == null) {
            return null; // a response from the client; nothing to do
        }
        if (id == null || id.isNull()) {
            return null; // notification (e.g. notifications/initialized)
        }
        JsonNode params = message.path("params");
        try {
            return switch (method) {
                case "initialize" -> result(id, initialize(params));
                case "ping" -> result(id, mapper.createObjectNode());
                case "tools/list" -> result(id, listTools());
                case "tools/call" -> result(id, callTool(params));
                default -> error(id, -32601, "Method not found: " + method);
            };
        } catch (InvalidParams e) {
            return error(id, -32602, e.getMessage());
        } catch (RuntimeException e) {
            log.error("MCP request failed", e);
            return error(id, -32603, "Internal error");
        }
    }

    private ObjectNode initialize(JsonNode params) {
        String requested = params.path("protocolVersion").asText("");
        String version = SUPPORTED_PROTOCOL_VERSIONS.contains(requested) ? requested : SUPPORTED_PROTOCOL_VERSIONS.get(0);
        ObjectNode result = mapper.createObjectNode();
        result.put("protocolVersion", version);
        ObjectNode capabilities = result.putObject("capabilities");
        capabilities.putObject("tools").put("listChanged", false);
        ObjectNode info = result.putObject("serverInfo");
        info.put("name", "assetproof");
        info.put("title", "AssetProof");
        info.put("version", "1.0.0");
        result.put("instructions", SERVER_INSTRUCTIONS);
        return result;
    }

    private ObjectNode listTools() {
        ObjectNode result = mapper.createObjectNode();
        ArrayNode list = result.putArray("tools");
        for (McpTool tool : registry.all()) {
            ObjectNode t = list.addObject();
            t.put("name", tool.name());
            t.put("title", tool.title());
            t.put("description", tool.description());
            t.set("inputSchema", mapper.valueToTree(tool.inputSchema()));
            ObjectNode annotations = t.putObject("annotations");
            annotations.put("title", tool.title());
            annotations.put("readOnlyHint", tool.readOnly());
            annotations.put("destructiveHint", false);
            annotations.put("openWorldHint", false);
        }
        return result;
    }

    private ObjectNode callTool(JsonNode params) {
        String name = params.path("name").asText(null);
        if (name == null) {
            throw new InvalidParams("Missing tool name");
        }
        McpTool tool = registry.get(name);
        if (tool == null) {
            throw new InvalidParams("Unknown tool: " + name);
        }
        JsonNode args = params.path("arguments");
        if (args.isMissingNode() || args.isNull()) {
            args = mapper.createObjectNode();
        }
        if (!args.isObject()) {
            throw new InvalidParams("Tool arguments must be an object");
        }
        AuthenticatedUser me = CurrentUser.get();
        ObjectNode result = mapper.createObjectNode();
        try {
            JsonNode arguments = args;
            // One transaction per tool call: a multi-step tool either fully succeeds or changes nothing.
            Object value = tx.execute(status -> tool.handler().handle(me, arguments));
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("success", true);
            payload.put("data", value);
            JsonNode structured = mapper.valueToTree(payload);
            result.putArray("content").addObject().put("type", "text").put("text", structured.toString());
            result.set("structuredContent", structured);
            result.put("isError", false);
            log.info("MCP tool {} executed by user {}", name, me.userId());
        } catch (ApiException e) {
            // Business errors are returned as tool results so Claude can read and correct them.
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("success", false);
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("code", e.getCode());
            err.put("message", e.getMessage());
            if (e.getDetails() != null && !e.getDetails().isEmpty()) err.put("details", e.getDetails());
            payload.put("error", err);
            JsonNode structured = mapper.valueToTree(payload);
            result.putArray("content").addObject().put("type", "text")
                    .put("text", e.getCode() + ": " + e.getMessage());
            result.set("structuredContent", structured);
            result.put("isError", true);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            result.putArray("content").addObject().put("type", "text")
                    .put("text", "CONFLICT: The request conflicts with existing data");
            result.put("isError", true);
        }
        return result;
    }

    private ObjectNode result(JsonNode id, JsonNode result) {
        ObjectNode response = mapper.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id);
        response.set("result", result);
        return response;
    }

    private ObjectNode error(JsonNode id, int code, String message) {
        ObjectNode response = mapper.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id == null ? mapper.nullNode() : id);
        ObjectNode err = response.putObject("error");
        err.put("code", code);
        err.put("message", message);
        return response;
    }

    static class InvalidParams extends RuntimeException {
        InvalidParams(String message) {
            super(message);
        }
    }
}
