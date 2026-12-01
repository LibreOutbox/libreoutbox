// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The user's active connection to the client a consent screen is for. */
public record ConsentExistingConnectionResponse(
        UUID id,
        @Schema(
                        description =
                                "Workspaces the connection uses now (those the user still belongs to)")
                List<UUID> workspaceIds,
        @Schema(description = "Scopes granted now") List<String> scopes,
        Instant createdAt) {}
