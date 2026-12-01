// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.security;

import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.error.ErrorResponses;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Selects the workspace of a user request from the {@code X-Workspace-Id} header and attaches the
 * member's role and permissions. A malformed id or a workspace the user does not belong to is
 * rejected with 403 (indistinguishable, so workspace ids cannot be probed). API keys already carry
 * their workspace; a conflicting header is rejected.
 */
public class WorkspaceContextFilter extends OncePerRequestFilter {
    public static final String HEADER = "X-Workspace-Id";

    private final WorkspaceRoleLookup roles;
    private final ErrorResponses errors;

    public WorkspaceContextFilter(WorkspaceRoleLookup roles, ErrorResponses errors) {
        this.roles = roles;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HEADER);
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (header == null || !(authentication instanceof PrincipalAuthentication current)) {
            chain.doFilter(request, response);

            return;
        }

        Optional<LibreOutboxPrincipal> scoped = scope(current.getPrincipal(), header);

        if (scoped.isEmpty()) {
            errors.write(request, response, ErrorCode.FORBIDDEN);

            return;
        }

        SecurityContextHolder.getContext()
                .setAuthentication(new PrincipalAuthentication(scoped.get()));
        chain.doFilter(request, response);
    }

    private Optional<LibreOutboxPrincipal> scope(LibreOutboxPrincipal principal, String header) {
        Optional<UUID> workspaceId = parse(header);

        if (workspaceId.isEmpty()) {
            return Optional.empty();
        }

        if (!principal.isUser()) {
            return workspaceId.get().equals(principal.workspaceId())
                    ? Optional.of(principal)
                    : Optional.empty();
        }

        Optional<Role> role = roles.roleOf(principal.userId(), workspaceId.get());

        return role.map(r -> principal.inWorkspace(workspaceId.get(), r));
    }

    private static Optional<UUID> parse(String header) {
        try {
            return Optional.of(UUID.fromString(header.trim()));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }
}
