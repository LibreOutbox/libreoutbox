// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * The single error shape returned by every endpoint, also by security filters and for unmapped
 * paths. Clients branch on {@code error.code}; messages may change between versions.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(name = "ErrorResponse", description = "Error response")
public record ErrorResponse(
        @Schema(description = "The error") ErrorDetail error,
        @Schema(description = "When the error occurred") Instant timestamp,
        @Schema(description = "Request path", example = "/api/v1/contacts") @Nullable String path,
        @Schema(
                        description =
                                "Trace id of the request; quote it when reporting a problem so"
                                        + " operators can find the logs and traces",
                        example = "4bf92f3577b34da6a3ce929d0e0e4736")
                @Nullable String traceId) {}
