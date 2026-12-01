// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.security;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Authorization checks referenced from {@code @PreAuthorize} expressions as {@code @authz}. Every
 * API operation states the permission it needs; services additionally scope data by workspace.
 */
@Component("authz")
@RequiredArgsConstructor
public class Authz {
    private final WorkspaceRoleLookup roles;

    /** Whether the caller holds the permission in the selected workspace. */
    public boolean can(String permission) {
        Permission required = parse(permission);
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        if (principal.workspaceId() == null) {
            throw new ApiException(
                    ErrorCode.WORKSPACE_REQUIRED, ErrorCode.WORKSPACE_REQUIRED.defaultMessage());
        }

        return principal.has(required);
    }

    /**
     * Whether the caller holds at least one of the permissions in the selected workspace (for
     * endpoints that filter their result by permission, such as the quick search).
     */
    public boolean canAny(String... permissions) {
        for (String permission : permissions) {
            if (can(permission)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Whether the signed-in user holds the permission in the given workspace (for endpoints
     * addressing a workspace by path). API keys may only address their own workspace.
     */
    public boolean canIn(UUID workspaceId, String permission) {
        Permission required = parse(permission);
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        if (!principal.isUser()) {
            return workspaceId.equals(principal.workspaceId()) && principal.has(required);
        }

        return roles.roleOf(principal.userId(), workspaceId)
                .map(role -> role.permissions().contains(required))
                .orElse(false);
    }

    /** Whether the caller is a signed-in person (not an API key). */
    public boolean isUser() {
        return CurrentPrincipal.find().map(LibreOutboxPrincipal::isUser).orElse(false);
    }

    /** Whether the caller is an OAuth client (MCP connection) acting for a person. */
    public boolean isOAuthClient() {
        return CurrentPrincipal.find()
                .map(p -> p.type() == PrincipalType.OAUTH_CLIENT)
                .orElse(false);
    }

    private static Permission parse(String permission) {
        return Permission.fromValue(permission)
                .orElseThrow(
                        () -> new IllegalArgumentException("Unknown permission " + permission));
    }
}
