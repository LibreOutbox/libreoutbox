// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * A validation failure of one request field. Failures inside a text document (for example a
 * template part) also carry their position and, when the problem is in a document the field
 * includes (a template partial), that document's name.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Validation failure of a single field")
public record FieldErrorResponse(
        @Schema(description = "Path of the field", example = "email") String field,
        @Schema(description = "Stable validation code", example = "INVALID") String code,
        @Schema(description = "Human-readable message") String message,
        @Schema(description = "1-based line of the problem inside the field's text", example = "3")
                @Nullable Integer line,
        @Schema(
                        description = "1-based column of the problem inside the field's text",
                        example = "5")
                @Nullable Integer column,
        @Schema(
                        description =
                                "Name of the included document (template partial) the line and"
                                        + " column refer to, when the problem is not in the field"
                                        + " itself",
                        example = "footer")
                @Nullable String partial) {

    public FieldErrorResponse(String field, String code, String message) {
        this(field, code, message, null, null, null);
    }
}
