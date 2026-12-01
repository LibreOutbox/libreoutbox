// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.apikeys.security;

import com.libreoutbox.apikeys.service.ApiKeyService;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.error.ErrorResponses;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.web.ApiPaths;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates {@code Authorization: Bearer lo_...} requests. A bearer credential that looks like
 * an API key but is invalid is rejected immediately (no fallback to cookies), so clients get a
 * clear 401. Not on the MCP endpoint: MCP is only reachable with OAuth access tokens issued for it,
 * so an API key there is treated like any other foreign token and rejected by the MCP filter.
 */
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {
    private static final String BEARER = "Bearer ";

    private final ApiKeyService keys;
    private final ErrorResponses errors;

    public ApiKeyAuthenticationFilter(ApiKeyService keys, ErrorResponses errors) {
        this.keys = keys;
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return ApiPaths.isMcp(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String secret = bearerApiKey(request);

        if (secret == null) {
            chain.doFilter(request, response);

            return;
        }

        Optional<LibreOutboxPrincipal> principal = keys.authenticate(secret);

        if (principal.isEmpty()) {
            errors.write(
                    request,
                    response,
                    ErrorCode.UNAUTHENTICATED,
                    "The API key is invalid, expired or revoked.");

            return;
        }

        SecurityContextHolder.getContext()
                .setAuthentication(new PrincipalAuthentication(principal.get()));
        chain.doFilter(request, response);
    }

    /** The API key from the Authorization header, or null when the request carries none. */
    public static String bearerApiKey(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            return null;
        }

        String token = header.substring(BEARER.length()).trim();

        return token.startsWith(ApiKeyService.KEY_PREFIX) ? token : null;
    }
}
