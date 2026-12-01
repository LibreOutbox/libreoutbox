// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audit.api.dto;

import com.libreoutbox.audit.model.AuditActorType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Who performed an audited action, ready to display. */
@Schema(description = "Who performed the action")
public record AuditActorResponse(
        AuditActorType type,
        @Schema(
                        description =
                                "The user (USER, OAUTH_CLIENT) or API key (API_KEY); null for"
                                        + " SYSTEM")
                @Nullable UUID id,
        @Schema(
                        description =
                                "The user's name (or email), the API key's name, \"<user> via"
                                        + " <client>\" for MCP clients, \"System\", or"
                                        + " \"Deleted user\" / \"Deleted API key\" when it no"
                                        + " longer exists",
                        example = "Ada Lovelace")
                String displayName,
        @Schema(description = "The user's email (USER, OAUTH_CLIENT) when the user still exists")
                @Nullable String email,
        @Schema(description = "The API key's display prefix (API_KEY)", example = "lo_AbCdEfG")
                @Nullable String apiKeyPrefix,
        @Schema(description = "The MCP client's name (OAUTH_CLIENT), when known")
                @Nullable String clientName) {}
