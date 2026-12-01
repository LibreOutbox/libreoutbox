// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.security;

import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.web.ApiPaths;
import com.libreoutbox.identity.service.ExternalIdentityService;
import com.libreoutbox.spi.identity.ExternalIdentity;
import com.libreoutbox.spi.identity.ExternalIdentityResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates requests through the registered {@link ExternalIdentityResolver} beans, if any. Not
 * on the MCP endpoint: it only accepts tokens issued for it (audience-bound OAuth tokens) and API
 * keys, so credentials meant for other services are never passed through.
 */
public class ExternalIdentityFilter extends OncePerRequestFilter {
    private final List<ExternalIdentityResolver> resolvers;
    private final ExternalIdentityService identities;

    public ExternalIdentityFilter(
            List<ExternalIdentityResolver> resolvers, ExternalIdentityService identities) {
        this.resolvers = List.copyOf(resolvers);
        this.identities = identities;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return resolvers.isEmpty() || ApiPaths.isMcp(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null) {
            resolve(request)
                    .flatMap(identities::provision)
                    .map(LibreOutboxPrincipal::user)
                    .map(PrincipalAuthentication::new)
                    .ifPresent(SecurityContextHolder.getContext()::setAuthentication);
        }

        chain.doFilter(request, response);
    }

    private Optional<ExternalIdentity> resolve(HttpServletRequest request) {
        for (ExternalIdentityResolver resolver : resolvers) {
            Optional<ExternalIdentity> identity = resolver.resolve(request);

            if (identity.isPresent()) {
                return identity;
            }
        }

        return Optional.empty();
    }
}
