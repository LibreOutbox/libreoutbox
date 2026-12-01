// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Code, message and optional details of an {@link ErrorResponse}. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
@Schema(name = "ErrorDetail", description = "Error code, message and field-level failures")
public record ErrorDetail(
        @Schema(description = "Stable error code", example = "VALIDATION_FAILED") String code,
        @Schema(description = "Human-readable message", example = "The request is invalid.")
                String message,
        @Schema(
                        description = "Optional detail that helps fixing the request",
                        example = "Required header 'X-Workspace-Id' is missing.")
                @Nullable String details,
        @Schema(description = "Field-level validation failures")
                @Nullable List<FieldErrorResponse> fields) {}
