// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Everything the dashboard needs to render the consent screen of a pending authorization. */
public record AuthorizationRequestResponse(
        OAuthClientSummaryResponse client,
        @Schema(description = "Where the user is sent back after the decision") String redirectUri,
        @Schema(
                        description =
                                "Host of the redirect URI; show it prominently (MCP authorization"
                                        + " specification)")
                String redirectHost,
        @Schema(
                        description =
                                "Every registered redirect URI is a loopback address: any local"
                                        + " program could pose as this client, so warn the user")
                boolean loopbackRedirect,
        @Schema(description = "The protected resource (the MCP endpoint)") String resource,
        @Schema(description = "The requested scopes, grouped by area for display")
                List<OAuthScopeGroupResponse> scopeGroups,
        @Schema(
                        description =
                                "The user's workspaces; the connection may use one or more of"
                                        + " them")
                List<ConsentWorkspaceResponse> workspaces,
        @Schema(
                        description =
                                "The user's existing connection to this client, when consenting"
                                        + " again; approving replaces its workspaces and scopes")
                @Nullable ConsentExistingConnectionResponse existingConnection,
        Instant expiresAt) {}
