// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import com.libreoutbox.mcp.model.McpConnection;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;

class McpToolExecutorTest {
    private static final UUID USER = UUID.randomUUID();
    private static final UUID GRANT = UUID.randomUUID();
    private static final UUID GRANTED = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    private final WorkspaceRoleLookup roles = mock(WorkspaceRoleLookup.class);
    private final McpToolExecutor executor = new McpToolExecutor(roles);
    private final AtomicReference<LibreOutboxPrincipal> seen = new AtomicReference<>();
    private final ToolCallback callback = mock(ToolCallback.class);

    @BeforeEach
    void captureCaller() {
        when(callback.call(anyString()))
                .thenAnswer(invocation -> {
                    seen.set(CurrentPrincipal.get());

                    return "{\"ok\":true}";
                });
    }

    @Test
    void given_grantedWorkspaceAndMember_when_called_then_runsInThatWorkspaceWithRoleAndScopes() {
        // GIVEN
        when(roles.roleOf(USER, GRANTED)).thenReturn(Optional.of(Role.VIEWER));

        // WHEN
        McpSchema.CallToolResult result = call(Map.of("workspaceId", GRANTED.toString()), true);

        // THEN
        assertThat(result.isError()).isFalse();
        assertThat(seen.get().workspaceId()).isEqualTo(GRANTED);
        assertThat(seen.get().credentialId()).isEqualTo(GRANT);
        assertThat(seen.get().permissions()).containsExactly(Permission.CONTACTS_READ);
    }

    @ParameterizedTest
    @MethodSource("refusedWorkspaces")
    void given_workspaceNotUsable_when_called_then_workspaceNotAllowedWithoutRunningTheTool(
            Object workspaceId, boolean member) {
        // GIVEN
        when(roles.roleOf(any(), any()))
                .thenReturn(member ? Optional.of(Role.OWNER) : Optional.empty());
        Map<String, Object> arguments = new HashMap<>();
        arguments.put("workspaceId", workspaceId);

        // WHEN
        McpSchema.CallToolResult result = call(arguments, true);

        // THEN
        assertThat(result.isError()).isTrue();
        assertThat(result.structuredContent().toString()).contains("WORKSPACE_NOT_ALLOWED");
        verify(callback, never()).call(anyString());
    }

    static Stream<Arguments> refusedWorkspaces() {
        return Stream.of(
                Arguments.of(OTHER.toString(), true),
                Arguments.of(GRANTED.toString(), false),
                Arguments.of("not-a-uuid", true),
                Arguments.of(null, true));
    }

    @Test
    void given_toolWithoutWorkspace_when_called_then_runsWithoutWorkspace() {
        // GIVEN
        Map<String, Object> arguments = Map.of();

        // WHEN
        McpSchema.CallToolResult result = call(arguments, false);

        // THEN
        assertThat(result.isError()).isFalse();
        assertThat(seen.get().workspaceId()).isNull();
        assertThat(seen.get().permissions()).isEmpty();
        verify(roles, never()).roleOf(any(), any());
    }

    @Test
    void given_noCapturedCaller_when_called_then_unauthenticated() {
        // WHEN
        McpSchema.CallToolResult result =
                executor.call(
                        McpTransportContext.EMPTY,
                        McpSchema.CallToolRequest.builder("list_contacts").build(),
                        callback,
                        Set.of(),
                        true);

        // THEN
        assertThat(result.structuredContent().toString()).contains("UNAUTHENTICATED");
    }

    private McpSchema.CallToolResult call(Map<String, Object> arguments, boolean workspaceScoped) {
        PrincipalAuthentication authentication =
                new PrincipalAuthentication(LibreOutboxPrincipal.oauthConnection(USER, GRANT));
        authentication.setDetails(
                new McpConnection(
                        USER,
                        GRANT,
                        Set.of(GRANTED),
                        Set.of(Permission.CONTACTS_READ, Permission.CONTACTS_WRITE)));
        McpTransportContext transport =
                McpTransportContext.create(Map.of(McpToolExecutor.AUTHENTICATION, authentication));

        return executor.call(
                transport,
                McpSchema.CallToolRequest.builder("list_contacts").arguments(arguments).build(),
                callback,
                Set.of(Permission.CONTACTS_READ),
                workspaceScoped);
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(ApiException.notFound("Contact"), "NOT_FOUND"),
                Arguments.of(
                        new RuntimeException("wrapped", ApiException.conflict("busy")), "CONFLICT"),
                Arguments.of(new AccessDeniedException("denied"), "contacts:write"),
                Arguments.of(new DataIntegrityViolationException("dup"), "CONFLICT"),
                Arguments.of(new IllegalArgumentException("bad json"), "BAD_REQUEST"),
                Arguments.of(new IllegalStateException("secret@example.com"), "INTERNAL_ERROR"));
    }

    @Test
    void given_rendererUnavailable_when_translated_then_theErrorIsRetryable() {
        // GIVEN
        ApiException unavailable =
                new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "The renderer is unavailable.");

        // WHEN
        McpSchema.CallToolResult result = McpToolExecutor.failure(unavailable, Set.of());

        // THEN
        assertThat(result.isError()).isTrue();
        assertThat(result.structuredContent().toString())
                .contains("SERVICE_UNAVAILABLE")
                .contains("retryable=true");
    }

    @Test
    void given_templateValidationFailure_when_translated_then_positionsAreKept() {
        // GIVEN
        ApiException invalid =
                new ApiException(
                        ErrorCode.VALIDATION_FAILED,
                        "The request is invalid.",
                        List.of(
                                new FieldErrorResponse(
                                        "html", "TEMPLATE_SYNTAX_ERROR", "m", 3, 7, "footer")));

        // WHEN
        McpSchema.CallToolResult result = McpToolExecutor.failure(invalid, Set.of());

        // THEN
        assertThat(result.structuredContent().toString())
                .contains("line=3")
                .contains("column=7")
                .contains("partial=footer")
                .doesNotContain("retryable");
    }

    @ParameterizedTest
    @MethodSource("failures")
    void given_exception_when_translated_then_safeErrorResultWithStableCode(
            RuntimeException exception, String expected) {
        // GIVEN
        Set<Permission> required = Set.of(Permission.CONTACTS_WRITE);

        // WHEN
        McpSchema.CallToolResult result = McpToolExecutor.failure(exception, required);

        // THEN
        assertThat(result.isError()).isTrue();
        assertThat(result.structuredContent().toString())
                .contains(expected)
                .doesNotContain("secret@example.com");
    }
}
