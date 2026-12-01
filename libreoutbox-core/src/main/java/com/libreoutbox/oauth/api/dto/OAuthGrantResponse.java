// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A connection: what a user allowed a client to do, and in which workspaces. */
public record OAuthGrantResponse(
        UUID id,
        @Nullable OAuthClientSummaryResponse client,
        OAuthGrantUserResponse user,
        @Schema(
                        description =
                                "Workspaces the connection may use. In the user's own list all of"
                                        + " them; in a workspace administrator's list only that"
                                        + " workspace")
                List<OAuthGrantWorkspaceResponse> workspaces,
        @Schema(
                        description =
                                "Granted scopes; at use time they are further limited to the"
                                        + " user's current role in the workspace a call addresses")
                List<String> scopes,
        Instant createdAt,
        @Nullable Instant lastUsedAt,
        @Schema(description = "Ends unless the client refreshes its tokens before")
                Instant expiresAt) {}
