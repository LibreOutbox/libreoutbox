// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** An OAuth protocol error (RFC 6749 section 5.2). */
@Schema(description = "OAuth error response (RFC 6749 section 5.2)")
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OAuthErrorResponse(
        @Schema(example = "invalid_grant") String error,
        @JsonProperty("error_description") @Schema(example = "The authorization code is invalid.")
                @Nullable String errorDescription) {}
