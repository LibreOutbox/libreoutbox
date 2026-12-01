// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.security;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * The authenticated caller. {@code workspaceId} and {@code permissions} are present once a
 * workspace is selected (sessions) or implied (API keys).
 *
 * @param type user, API key or OAuth client
 * @param userId the user, the creator of the API key, or the user who authorized the OAuth client
 * @param credentialId the API key or the OAuth grant, or {@code null} for users
 * @param workspaceId the selected workspace, or {@code null}
 * @param role the member's role in the selected workspace (for OAuth clients the authorizing user's
 *     current role), or {@code null}
 * @param permissions permissions granted in the selected workspace
 */
public record LibreOutboxPrincipal(
        PrincipalType type,
        UUID userId,
        UUID credentialId,
        UUID workspaceId,
        Role role,
        Set<Permission> permissions) {

    public LibreOutboxPrincipal {
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
    }

    public static LibreOutboxPrincipal user(UUID userId) {
        return new LibreOutboxPrincipal(PrincipalType.USER, userId, null, null, null, Set.of());
    }

    public LibreOutboxPrincipal inWorkspace(UUID workspace, Role memberRole) {
        return new LibreOutboxPrincipal(
                type, userId, credentialId, workspace, memberRole, memberRole.permissions());
    }

    /**
     * An authenticated OAuth client (MCP connection) before a tool call selects a workspace: it
     * holds no workspace and no permissions.
     */
    public static LibreOutboxPrincipal oauthConnection(UUID userId, UUID grantId) {
        return new LibreOutboxPrincipal(
                PrincipalType.OAUTH_CLIENT, userId, grantId, null, null, Set.of());
    }

    /**
     * An OAuth client acting for a user in one of the workspaces of its grant, for one tool call:
     * it holds the permissions of the user's current role there that the user also granted to the
     * client.
     */
    public static LibreOutboxPrincipal oauthClient(
            UUID userId,
            UUID grantId,
            UUID workspaceId,
            Role memberRole,
            Set<Permission> grantedScopes) {
        Set<Permission> effective = EnumSet.noneOf(Permission.class);

        for (Permission permission : grantedScopes) {
            if (memberRole.permissions().contains(permission) && !permission.humanOnly()) {
                effective.add(permission);
            }
        }

        return new LibreOutboxPrincipal(
                PrincipalType.OAUTH_CLIENT, userId, grantId, workspaceId, memberRole, effective);
    }

    public boolean isUser() {
        return type == PrincipalType.USER;
    }

    public boolean has(Permission permission) {
        return permissions.contains(permission);
    }
}
