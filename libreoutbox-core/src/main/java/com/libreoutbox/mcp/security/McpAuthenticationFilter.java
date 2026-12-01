// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.security;

import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.error.ErrorResponses;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.security.PrincipalType;
import com.libreoutbox.common.web.ApiPaths;
import com.libreoutbox.mcp.config.McpResource;
import com.libreoutbox.mcp.model.McpConnection;
import com.libreoutbox.spi.oauth.AccessTokenGrant;
import com.libreoutbox.spi.oauth.AccessTokenResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates the MCP endpoint, which accepts only OAuth access tokens issued for the MCP server
 * (audience check by the {@link AccessTokenResolver}, RFC 8707). Every other bearer credential,
 * including LibreOutbox API keys ({@code lo_...}, whose filter skips this path) and tokens for
 * another audience, gets a 401 with {@code error="invalid_token"} and the protected resource
 * metadata URL, so the client starts the OAuth flow. As defence in depth, any other principal an
 * earlier filter may have authenticated (an API key, a session, an external identity) is discarded
 * here, so only an OAuth client principal ever reaches a tool. Access tokens are only accepted
 * here, never on other API paths, and never forwarded.
 *
 * <p>The principal has no workspace: the token's grant ({@link McpConnection}, with the workspaces
 * it may use as of this request) is attached as the authentication's details, and every tool call
 * selects one of those workspaces and checks the user's current membership and role there ({@code
 * McpToolExecutor}).
 */
public class McpAuthenticationFilter extends OncePerRequestFilter {
    private static final String BEARER = "Bearer ";

    private final Supplier<AccessTokenResolver> resolver;
    private final McpResource resource;
    private final ErrorResponses errors;

    public McpAuthenticationFilter(
            Supplier<AccessTokenResolver> resolver, McpResource resource, ErrorResponses errors) {
        this.resolver = resolver;
        this.resource = resource;
        this.errors = errors;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !ApiPaths.isMcp(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        discardForeignAuthentication();
        String token = bearerToken(request);

        if (token == null || SecurityContextHolder.getContext().getAuthentication() != null) {
            chain.doFilter(request, response);

            return;
        }

        Optional<AccessTokenGrant> grant = grant(token);

        if (grant.isEmpty()) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, resource.unauthorizedChallenge(true));
            errors.write(
                    request,
                    response,
                    ErrorCode.UNAUTHENTICATED,
                    "The access token is invalid, expired or revoked.");

            return;
        }

        SecurityContextHolder.getContext().setAuthentication(authentication(grant.get()));
        chain.doFilter(request, response);
    }

    /** The authentication of a valid token: a principal without workspace, with the grant. */
    static PrincipalAuthentication authentication(AccessTokenGrant grant) {
        Set<Permission> scopes = EnumSet.noneOf(Permission.class);
        grant.scopes().forEach(scope -> Permission.fromValue(scope).ifPresent(scopes::add));
        PrincipalAuthentication authentication =
                new PrincipalAuthentication(
                        LibreOutboxPrincipal.oauthConnection(grant.userId(), grant.grantId()));
        authentication.setDetails(
                new McpConnection(grant.userId(), grant.grantId(), grant.workspaceIds(), scopes));

        return authentication;
    }

    /**
     * Removes an authentication that is not an OAuth client's (the MCP endpoint accepts no other).
     */
    private static void discardForeignAuthentication() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication != null && !isOAuthClient(authentication)) {
            SecurityContextHolder.clearContext();
        }
    }

    /** Whether the authentication is an OAuth client acting for a user (the only MCP caller). */
    public static boolean isOAuthClient(Authentication authentication) {
        return authentication instanceof PrincipalAuthentication principal
                && principal.getPrincipal().type() == PrincipalType.OAUTH_CLIENT;
    }

    /** The grant of a valid token, or empty when it is invalid, expired or revoked. */
    private Optional<AccessTokenGrant> grant(String token) {
        AccessTokenResolver tokens = resolver.get();

        if (tokens == null) {
            return Optional.empty();
        }

        return tokens.resolve(token, resource.uri());
    }

    private static String bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            return null;
        }

        String token = header.substring(BEARER.length()).trim();

        return token.isEmpty() ? null : token;
    }
}
