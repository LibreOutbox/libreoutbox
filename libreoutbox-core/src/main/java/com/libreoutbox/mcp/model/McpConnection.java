// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.model;

import com.libreoutbox.common.security.Permission;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.Authentication;

/**
 * The OAuth grant behind an MCP request, as resolved from its access token for this request: the
 * authentication's details. A tool call may only use one of {@code workspaceIds}, and only while
 * the user is still a member there.
 *
 * @param userId the user who authorized the client
 * @param grantId the grant (connection)
 * @param workspaceIds the workspaces the grant may use, read for this request
 * @param scopes the token's scopes, before they are limited to the user's role in a workspace
 */
public record McpConnection(
        UUID userId, UUID grantId, Set<UUID> workspaceIds, Set<Permission> scopes) {
    public McpConnection {
        workspaceIds = Set.copyOf(workspaceIds);
        scopes = Set.copyOf(scopes);
    }

    /** The grant of an MCP request's authentication, if it is an OAuth client's. */
    public static Optional<McpConnection> of(Authentication authentication) {
        return authentication != null && authentication.getDetails() instanceof McpConnection c
                ? Optional.of(c)
                : Optional.empty();
    }

    public boolean mayUse(UUID workspaceId) {
        return workspaceId != null && workspaceIds.contains(workspaceId);
    }
}
