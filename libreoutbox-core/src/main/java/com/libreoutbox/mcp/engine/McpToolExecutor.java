// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import com.libreoutbox.mcp.model.McpConnection;
import com.libreoutbox.mcp.model.McpToolResultError;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Runs a tool call as the authenticated MCP caller and turns the outcome into a tool result.
 *
 * <ul>
 *   <li>The caller is the principal the transport captured from the authenticated HTTP request,
 *       never a tool argument; the security context is installed only for the call and restored
 *       afterwards, so a reused worker thread never keeps another caller's identity.
 *   <li>Workspace-scoped tools take a required {@code workspaceId} argument. It must be one of the
 *       workspaces of the caller's grant (read from the database for this request) and the user
 *       must still be a member there; the call then runs as the client in that workspace with the
 *       user's current role's permissions limited to the granted scopes. Otherwise the result is
 *       {@code WORKSPACE_NOT_ALLOWED}, the same whether the workspace exists, was removed from the
 *       grant or the user left it, so workspace ids cannot be probed.
 *   <li>Results are always JSON objects (MCP requires {@code structuredContent} to be an object);
 *       anything else is wrapped as {@code {"result": ...}}. Null members are dropped, so results
 *       stay small and match the tool's output schema.
 *   <li>Failures become {@code isError} results with LibreOutbox's stable error codes. Exception
 *       messages are only passed on for {@link ApiException}s (which are written to be safe);
 *       everything else is reported generically and logged by type only, because messages can
 *       contain personal data or email content. {@code SERVICE_UNAVAILABLE} (for example the
 *       template renderer is down) is marked {@code retryable}, so an assistant retries later
 *       instead of changing its arguments.
 * </ul>
 */
@Slf4j
@Component
public class McpToolExecutor {
    /** Key of the captured {@link PrincipalAuthentication} in the transport context. */
    public static final String AUTHENTICATION = "libreoutbox.authentication";

    /** The argument that selects the workspace of a workspace-scoped tool. */
    public static final String WORKSPACE_ID = "workspaceId";

    private static final String RESULT = "result";

    private final WorkspaceRoleLookup roles;

    public McpToolExecutor(WorkspaceRoleLookup roles) {
        this.roles = roles;
    }

    public McpSchema.CallToolResult call(
            McpTransportContext transport,
            McpSchema.CallToolRequest request,
            ToolCallback callback,
            Set<Permission> requiredScopes,
            boolean workspaceScoped) {
        Object captured = transport == null ? null : transport.get(AUTHENTICATION);

        if (!(captured instanceof PrincipalAuthentication authentication)) {
            return error(ErrorCode.UNAUTHENTICATED, ErrorCode.UNAUTHENTICATED.defaultMessage());
        }

        Map<String, Object> arguments =
                request.arguments() == null ? Map.of() : request.arguments();
        Optional<PrincipalAuthentication> caller =
                workspaceScoped
                        ? inWorkspace(authentication, arguments.get(WORKSPACE_ID))
                        : Optional.of(authentication);

        if (caller.isEmpty()) {
            return error(
                    ErrorCode.WORKSPACE_NOT_ALLOWED,
                    ErrorCode.WORKSPACE_NOT_ALLOWED.defaultMessage());
        }

        SecurityContext previous = SecurityContextHolder.getContext();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(caller.get());
        SecurityContextHolder.setContext(context);

        try {
            String output = callback.call(Json.write(arguments));

            return success(structured(output));
        } catch (RuntimeException exception) {
            return failure(exception, requiredScopes);
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    /**
     * The caller acting in the workspace the tool call names, when the grant includes it and the
     * user is still a member there; the permissions are the granted scopes within the user's
     * current role, looked up for this call.
     */
    private Optional<PrincipalAuthentication> inWorkspace(
            PrincipalAuthentication authentication, Object argument) {
        Optional<McpConnection> connection = McpConnection.of(authentication);
        Optional<UUID> workspaceId = workspaceId(argument);

        if (connection.isEmpty()
                || workspaceId.isEmpty()
                || !connection.get().mayUse(workspaceId.get())) {
            return Optional.empty();
        }

        McpConnection grant = connection.get();

        return roles.roleOf(grant.userId(), workspaceId.get())
                .map(role -> {
                    PrincipalAuthentication scoped =
                            new PrincipalAuthentication(
                                    LibreOutboxPrincipal.oauthClient(
                                            grant.userId(),
                                            grant.grantId(),
                                            workspaceId.get(),
                                            role,
                                            grant.scopes()));
                    scoped.setDetails(grant);

                    return scoped;
                });
    }

    private static Optional<UUID> workspaceId(Object argument) {
        if (!(argument instanceof String text)) {
            return Optional.empty();
        }

        try {
            return Optional.of(UUID.fromString(text));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    private static Object structured(String output) {
        Object value =
                withoutNulls(
                        output == null || output.isBlank()
                                ? null
                                : Json.read(output, Object.class));

        return value instanceof Map<?, ?> ? value : Collections.singletonMap(RESULT, value);
    }

    /**
     * Drops absent (null) object members recursively: results stay small, and they match the output
     * schema, which describes every property as optional but never as null.
     */
    private static Object withoutNulls(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> copy = new LinkedHashMap<>();
            map.forEach((key, member) -> {
                if (member != null) {
                    copy.put(key, withoutNulls(member));
                }
            });

            return copy;
        }

        if (value instanceof List<?> list) {
            return list.stream().map(McpToolExecutor::withoutNulls).toList();
        }

        return value;
    }

    private static McpSchema.CallToolResult success(Object structured) {
        return McpSchema.CallToolResult.builder()
                .addTextContent(Json.write(structured))
                .structuredContent(structured)
                .isError(false)
                .build();
    }

    static McpSchema.CallToolResult failure(
            RuntimeException exception, Set<Permission> requiredScopes) {
        Throwable cause = exception;

        while (cause != null) {
            if (cause instanceof ApiException api) {
                return result(
                        new McpToolResultError(
                                api.code().name(),
                                api.getMessage(),
                                api.fieldErrors().stream()
                                        .map(f ->
                                                new McpToolResultError.Field(
                                                        f.field(),
                                                        f.code(),
                                                        f.message(),
                                                        f.line(),
                                                        f.column(),
                                                        f.partial()))
                                        .toList(),
                                List.of(),
                                api.code() == ErrorCode.SERVICE_UNAVAILABLE ? Boolean.TRUE : null));
            }

            if (cause instanceof ConstraintViolationException validation) {
                return result(
                        new McpToolResultError(
                                ErrorCode.VALIDATION_FAILED.name(),
                                ErrorCode.VALIDATION_FAILED.defaultMessage(),
                                validation.getConstraintViolations().stream()
                                        .map(McpToolExecutor::field)
                                        .sorted(
                                                Comparator.comparing(
                                                        McpToolResultError.Field::field))
                                        .toList(),
                                List.of()));
            }

            if (cause instanceof AccessDeniedException) {
                return result(
                        new McpToolResultError(
                                ErrorCode.FORBIDDEN.name(),
                                "This client lacks a permission the tool needs. Reconnect with"
                                        + " the required scopes, or ask a workspace administrator"
                                        + " for a role that has them.",
                                List.of(),
                                requiredScopes.stream().map(Permission::value).sorted().toList()));
            }

            if (cause instanceof OptimisticLockingFailureException
                    || cause instanceof DataIntegrityViolationException) {
                return error(ErrorCode.CONFLICT, ErrorCode.CONFLICT.defaultMessage());
            }

            cause = cause.getCause();
        }

        if (exception instanceof IllegalArgumentException
                || exception.getCause() instanceof IllegalArgumentException) {
            return error(ErrorCode.BAD_REQUEST, "The tool arguments are malformed.");
        }

        log.warn("MCP tool call failed: {}", exception.getClass().getName());

        return error(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.defaultMessage());
    }

    private static McpToolResultError.Field field(ConstraintViolation<?> violation) {
        String path = violation.getPropertyPath().toString();
        int dot = path.indexOf('.');
        String field = dot < 0 ? path : path.substring(dot + 1);
        String constraint =
                violation
                        .getConstraintDescriptor()
                        .getAnnotation()
                        .annotationType()
                        .getSimpleName();

        return new McpToolResultError.Field(field, codeOf(constraint), violation.getMessage());
    }

    private static String codeOf(String constraint) {
        return switch (constraint) {
            case "NotNull", "NotBlank", "NotEmpty" -> "REQUIRED";
            case "Size", "Length" -> "LENGTH";
            case "Min", "Max", "Positive", "PositiveOrZero", "DecimalMin", "DecimalMax" -> "RANGE";
            case "Email" -> "EMAIL";
            default -> "INVALID";
        };
    }

    private static McpSchema.CallToolResult error(ErrorCode code, String message) {
        return result(new McpToolResultError(code.name(), message, List.of(), List.of()));
    }

    private static McpSchema.CallToolResult result(McpToolResultError error) {
        Map<String, Object> structured = Map.of("error", Json.convert(error, Map.class));

        return McpSchema.CallToolResult.builder()
                .addTextContent(Json.write(structured))
                .structuredContent(structured)
                .isError(true)
                .build();
    }
}
