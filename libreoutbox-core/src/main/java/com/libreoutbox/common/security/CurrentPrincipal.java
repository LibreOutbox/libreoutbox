// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.security;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Access to the authenticated caller of the current request. */
public final class CurrentPrincipal {
    private CurrentPrincipal() {}

    public static Optional<LibreOutboxPrincipal> find() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication instanceof PrincipalAuthentication principalAuthentication) {
            return Optional.of(principalAuthentication.getPrincipal());
        }

        return Optional.empty();
    }

    public static LibreOutboxPrincipal get() {
        return find().orElseThrow(() ->
                new ApiException(
                        ErrorCode.UNAUTHENTICATED, ErrorCode.UNAUTHENTICATED.defaultMessage()));
    }

    /** The selected workspace; fails with {@code WORKSPACE_REQUIRED} when none is selected. */
    public static UUID workspaceId() {
        UUID workspaceId = get().workspaceId();

        if (workspaceId == null) {
            throw new ApiException(
                    ErrorCode.WORKSPACE_REQUIRED, ErrorCode.WORKSPACE_REQUIRED.defaultMessage());
        }

        return workspaceId;
    }

    /** The signed-in user; fails with {@code FORBIDDEN} for API keys. */
    public static UUID userId() {
        LibreOutboxPrincipal principal = get();

        if (!principal.isUser()) {
            throw ApiException.forbidden("This operation requires a signed-in user.");
        }

        return principal.userId();
    }
}
