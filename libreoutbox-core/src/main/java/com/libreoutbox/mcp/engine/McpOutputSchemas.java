// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

import com.libreoutbox.common.json.Json;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.mcp.annotation.method.tool.utils.McpJsonSchemaGenerator;

/**
 * The output schema of a tool, derived from its return type, describing the {@code
 * structuredContent} the {@link McpToolExecutor} returns. Clients may validate results against it
 * (and the MCP server does), so the schema is deliberately permissive where serialization varies:
 * absent values are omitted from results, so no property is required, and the response records are
 * not closed with {@code additionalProperties: false}. Results that are not JSON objects are
 * wrapped as {@code {"result": ...}}, exactly like the executor wraps them.
 */
final class McpOutputSchemas {
    private static final String RESULT = "result";

    private McpOutputSchemas() {}

    /** The output schema of a tool method. */
    static Map<String, Object> of(Method method) {
        Map<String, Object> schema =
                Json.readMap(
                        McpJsonSchemaGenerator.generateFromType(method.getGenericReturnType()));
        relax(schema);

        if ("object".equals(schema.get("type"))) {
            return schema;
        }

        schema.remove("$schema");
        Map<String, Object> wrapped = new LinkedHashMap<>();
        wrapped.put("type", "object");

        for (String definitions : List.of("$defs", "definitions")) {
            if (schema.containsKey(definitions)) {
                wrapped.put(definitions, schema.remove(definitions));
            }
        }

        wrapped.put("properties", Map.of(RESULT, schema));

        return wrapped;
    }

    @SuppressWarnings("unchecked")
    private static void relax(Object node) {
        if (node instanceof Map<?, ?> map) {
            Map<String, Object> schema = (Map<String, Object>) map;

            if (schema.get("required") instanceof List<?>) {
                schema.remove("required");
            }

            if (Boolean.FALSE.equals(schema.get("additionalProperties"))) {
                schema.remove("additionalProperties");
            }

            schema.values().forEach(McpOutputSchemas::relax);
        } else if (node instanceof List<?> list) {
            list.forEach(McpOutputSchemas::relax);
        }
    }
}
