// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.security;

import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.error.ErrorResponses;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import com.libreoutbox.common.web.ApiPaths;
import com.libreoutbox.common.web.FixedWindowRateLimiter;
import com.libreoutbox.mcp.config.McpResource;
import com.libreoutbox.mcp.engine.McpToolExecutor;
import com.libreoutbox.mcp.model.McpConnection;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Request-level policies of the MCP endpoint, after authentication.
 *
 * <ul>
 *   <li>Rate limit per OAuth grant or, unauthenticated, per client address; per node.
 *   <li>Step-up authorization (MCP authorization specification, "Scope Challenge Handling"): a
 *       {@code tools/call} with an OAuth token that lacks a scope the tool needs, but which the
 *       user's role would allow, answers 403 with {@code WWW-Authenticate: Bearer
 *       error="insufficient_scope", scope="..."}, so the client can ask the user for the missing
 *       scope. The role is the user's current role in the workspace the call names, when the grant
 *       may use it. When the role itself lacks the permission, or the workspace is not allowed, the
 *       call proceeds and the tool returns a {@code FORBIDDEN} or {@code WORKSPACE_NOT_ALLOWED}
 *       result, because re-authorizing would not help.
 * </ul>
 */
public class McpRequestFilter extends OncePerRequestFilter {
    private final FixedWindowRateLimiter limiter;
    private final Supplier<Map<String, Set<Permission>>> toolPermissions;
    private final WorkspaceRoleLookup roles;
    private final McpResource resource;
    private final ErrorResponses errors;
    private final int maxBodyBytes;

    public McpRequestFilter(
            FixedWindowRateLimiter limiter,
            Supplier<Map<String, Set<Permission>>> toolPermissions,
            WorkspaceRoleLookup roles,
            McpResource resource,
            ErrorResponses errors,
            long maxBodyBytes) {
        this.limiter = limiter;
        this.toolPermissions = toolPermissions;
        this.roles = roles;
        this.resource = resource;
        this.errors = errors;
        this.maxBodyBytes = (int) Math.min(Integer.MAX_VALUE, maxBodyBytes);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !ApiPaths.isMcp(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<LibreOutboxPrincipal> principal = CurrentPrincipal.find();
        Optional<McpConnection> connection =
                McpConnection.of(SecurityContextHolder.getContext().getAuthentication());

        if (!limiter.tryAcquire(rateLimitKey(principal, request))) {
            response.setHeader(
                    HttpHeaders.RETRY_AFTER, String.valueOf(limiter.retryAfterSeconds()));
            errors.write(request, response, ErrorCode.RATE_LIMITED);

            return;
        }

        if (connection.isEmpty() || !"POST".equals(request.getMethod())) {
            chain.doFilter(request, response);

            return;
        }

        CachedBodyRequest cached = new CachedBodyRequest(request, maxBodyBytes);
        Set<Permission> missing = missingScopes(connection.get(), cached.body());

        if (missing.isEmpty()) {
            chain.doFilter(cached, response);

            return;
        }

        response.setHeader(
                HttpHeaders.WWW_AUTHENTICATE,
                resource.insufficientScopeChallenge(
                        missing.stream()
                                .map(Permission::value)
                                .sorted()
                                .collect(Collectors.joining(" "))));
        errors.write(
                request,
                response,
                ErrorCode.FORBIDDEN,
                "The client lacks the scopes this tool needs; authorize them again.");
    }

    /**
     * Scopes the tool of a {@code tools/call} needs that the token lacks but the user's role in the
     * called workspace grants. Malformed messages, tools without a workspace and workspaces the
     * grant may not use yield none; the transport and the tool executor answer them.
     */
    Set<Permission> missingScopes(McpConnection connection, byte[] body) {
        Set<Permission> missing = EnumSet.noneOf(Permission.class);
        Optional<ToolCall> call = calledTool(body);

        if (call.isEmpty()) {
            return Set.of();
        }

        Set<Permission> required = toolPermissions.get().getOrDefault(call.get().name(), Set.of());
        required.stream().filter(p -> !connection.scopes().contains(p)).forEach(missing::add);

        if (missing.isEmpty() || !connection.mayUse(call.get().workspaceId())) {
            return Set.of();
        }

        return roles.roleOf(connection.userId(), call.get().workspaceId())
                .filter(role -> role.permissions().containsAll(missing))
                .map(role -> Collections.unmodifiableSet(missing))
                .orElse(Set.of());
    }

    /** The tool a {@code tools/call} names, with its workspace argument if it is a valid id. */
    private record ToolCall(String name, UUID workspaceId) {}

    private static Optional<ToolCall> calledTool(byte[] body) {
        try {
            Map<String, Object> message = Json.readMap(new String(body, StandardCharsets.UTF_8));

            if (!"tools/call".equals(message.get("method"))
                    || !(message.get("params") instanceof Map<?, ?> params)
                    || !(params.get("name") instanceof String name)) {
                return Optional.empty();
            }

            return Optional.of(new ToolCall(name, workspaceId(params.get("arguments"))));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    private static UUID workspaceId(Object arguments) {
        if (arguments instanceof Map<?, ?> map
                && map.get(McpToolExecutor.WORKSPACE_ID) instanceof String text) {
            try {
                return UUID.fromString(text);
            } catch (IllegalArgumentException exception) {
                return null;
            }
        }

        return null;
    }

    private static String rateLimitKey(
            Optional<LibreOutboxPrincipal> principal, HttpServletRequest request) {
        return principal
                .filter(p -> p.credentialId() != null)
                .map(p -> "credential:" + p.credentialId())
                .orElseGet(() -> "address:" + request.getRemoteAddr());
    }
}
