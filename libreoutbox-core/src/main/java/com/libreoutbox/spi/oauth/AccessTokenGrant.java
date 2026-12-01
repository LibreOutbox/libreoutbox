// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.oauth;

import java.util.Set;
import java.util.UUID;

/**
 * What a valid access token grants: a client acting for one user in the workspaces of its grant
 * with the given scopes (permission names such as {@code contacts:read}). The resolver reads the
 * workspaces from its store on every request, so removing a workspace from a grant takes effect at
 * once. LibreOutbox checks on every tool call that the called workspace is one of them and that the
 * user is still a member, and intersects the scopes with the user's role in that workspace.
 *
 * @param userId the user who authorized the client
 * @param grantId the grant (connection) the token belongs to; used for auditing and rate limits
 * @param workspaceIds the workspaces the grant may use; empty means none
 * @param scopes granted scopes; unknown values are ignored
 */
public record AccessTokenGrant(
        UUID userId, UUID grantId, Set<UUID> workspaceIds, Set<String> scopes) {
    public AccessTokenGrant {
        workspaceIds = workspaceIds == null ? Set.of() : Set.copyOf(workspaceIds);
        scopes = scopes == null ? Set.of() : Set.copyOf(scopes);
    }
}
