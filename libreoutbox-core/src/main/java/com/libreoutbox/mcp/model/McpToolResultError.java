// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * The error object returned in a failed tool result: the same stable codes as the REST API, so an
 * assistant can react to {@code FORBIDDEN}, {@code NOT_FOUND} or {@code PRECONDITION_FAILED}.
 *
 * @param code stable error code
 * @param message safe human-readable message
 * @param fields field-level validation failures
 * @param requiredScopes the scopes the tool needs, when the credential lacks one of them
 * @param retryable {@code true} when the same call may succeed later unchanged (a dependency such
 *     as the template renderer is temporarily unavailable), otherwise absent
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record McpToolResultError(
        String code,
        String message,
        List<Field> fields,
        List<String> requiredScopes,
        Boolean retryable) {

    public McpToolResultError(
            String code, String message, List<Field> fields, List<String> requiredScopes) {
        this(code, message, fields, requiredScopes, null);
    }

    /**
     * A field-level validation failure; template problems also carry their 1-based line and column
     * and the partial they are in.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Field(
            String field,
            String code,
            String message,
            Integer line,
            Integer column,
            String partial) {

        public Field(String field, String code, String message) {
            this(field, code, message, null, null, null);
        }
    }
}
