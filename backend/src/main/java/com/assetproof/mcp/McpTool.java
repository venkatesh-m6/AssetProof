package com.assetproof.mcp;

import com.assetproof.security.AuthenticatedUser;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/**
 * One MCP tool: a name, a description Claude reads, a JSON Schema for its arguments,
 * and a handler that calls the same business services as the REST API.
 */
public record McpTool(String name, String title, String description, Map<String, Object> inputSchema,
                      boolean readOnly, Handler handler) {

    @FunctionalInterface
    public interface Handler {
        Object handle(AuthenticatedUser user, JsonNode arguments);
    }
}
