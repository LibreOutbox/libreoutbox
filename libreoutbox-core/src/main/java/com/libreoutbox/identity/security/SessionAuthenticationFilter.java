// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.security;

import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.web.ApiPaths;
import com.libreoutbox.identity.service.SessionCookies;
import com.libreoutbox.identity.service.SessionService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates requests carrying a valid session cookie. An invalid or expired cookie leaves the
 * request anonymous, so public endpoints keep working and protected ones answer 401. The MCP
 * endpoint never accepts cookies (only bearer credentials), so it needs no CSRF protection.
 */
public class SessionAuthenticationFilter extends OncePerRequestFilter {
    private final SessionService sessions;

    public SessionAuthenticationFilter(SessionService sessions) {
        this.sessions = sessions;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return ApiPaths.isMcp(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            sessions.authenticate(SessionCookies.read(request))
                    .map(LibreOutboxPrincipal::user)
                    .map(PrincipalAuthentication::new)
                    .ifPresent(SecurityContextHolder.getContext()::setAuthentication);
        }

        chain.doFilter(request, response);
    }
}
