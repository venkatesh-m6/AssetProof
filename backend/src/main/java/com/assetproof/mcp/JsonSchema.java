package com.assetproof.mcp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Small builder for MCP tool input schemas (JSON Schema objects).
 */
final class JsonSchema {

    private final Map<String, Object> properties = new LinkedHashMap<>();
    private final List<String> required = new ArrayList<>();

    static JsonSchema object() {
        return new JsonSchema();
    }

    JsonSchema string(String name, String description, boolean isRequired) {
        return prop(name, Map.of("type", "string", "description", description), isRequired);
    }

    JsonSchema uuid(String name, String description, boolean isRequired) {
        return prop(name, Map.of("type", "string", "format", "uuid", "description", description), isRequired);
    }

    JsonSchema date(String name, String description, boolean isRequired) {
        return prop(name, Map.of("type", "string", "format", "date",
                "description", description + " (YYYY-MM-DD)"), isRequired);
    }

    JsonSchema integer(String name, String description, boolean isRequired, int min, int max) {
        return prop(name, Map.of("type", "integer", "description", description, "minimum", min, "maximum", max),
                isRequired);
    }

    JsonSchema bool(String name, String description, boolean isRequired) {
        return prop(name, Map.of("type", "boolean", "description", description), isRequired);
    }

    JsonSchema enumeration(String name, String description, boolean isRequired, Enum<?>... values) {
        List<String> names = Arrays.stream(values).map(Enum::name).toList();
        return prop(name, Map.of("type", "string", "enum", names, "description", description), isRequired);
    }

    JsonSchema array(String name, String description, boolean isRequired, Map<String, Object> items) {
        return prop(name, Map.of("type", "array", "description", description, "items", items), isRequired);
    }

    JsonSchema paging() {
        integer("page", "Zero-based page number (default 0)", false, 0, 10000);
        return integer("size", "Page size (default 20, max 100)", false, 1, 100);
    }

    private JsonSchema prop(String name, Map<String, Object> schema, boolean isRequired) {
        properties.put(name, schema);
        if (isRequired) required.add(name);
        return this;
    }

    Map<String, Object> build() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (!required.isEmpty()) schema.put("required", required);
        schema.put("additionalProperties", false);
        return schema;
    }

    Map<String, Object> asItems() {
        return build();
    }
}
