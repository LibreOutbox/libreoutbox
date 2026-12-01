// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

/** A successful token response (RFC 6749 section 5.1). */
@Schema(description = "Token response (RFC 6749 section 5.1)")
public record TokenResponse(
        @JsonProperty("access_token")
                @Schema(description = "Opaque access token for the MCP server")
                String accessToken,
        @JsonProperty("token_type") @Schema(example = "Bearer") String tokenType,
        @JsonProperty("expires_in") @Schema(example = "900") long expiresIn,
        @JsonProperty("refresh_token")
                @Schema(description = "Single-use refresh token; every refresh returns a new one")
                String refreshToken,
        @Schema(example = "contacts:read campaigns:read") String scope) {
    @Override
    public String toString() {
        return "TokenResponse[expiresIn=" + expiresIn + ", scope=" + scope + "]";
    }
}
