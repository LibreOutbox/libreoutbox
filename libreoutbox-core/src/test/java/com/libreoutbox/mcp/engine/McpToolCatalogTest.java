// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import com.libreoutbox.mcp.model.McpConnection;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;

class McpToolCatalogTest {

    /** A request record with one required and one optional component. */
    public record Item(@NotBlank String name, String note) {}

    public static class Tools implements McpToolSet {
        @McpTool(name = "echo_item", title = "Echo item", description = "Echoes the item")
        @PreAuthorize("@authz.can('contacts:read') and @authz.can('audiences:read')")
        public Item echo(
                @McpToolParam(description = "workspace") UUID workspaceId,
                @McpToolParam(description = "item") Item item) {
            return item;
        }

        @McpTool(name = "list_names", title = "List names", description = "Lists names")
        @PreAuthorize("@authz.can('contacts:read')")
        public List<String> names(@McpToolParam(description = "workspace") UUID workspaceId) {
            return List.of("a", "b");
        }

        @McpTool(name = "whoami", title = "Who am I", description = "Names the caller")
        @PreAuthorize("@authz.isOAuthClient()")
        public Map<String, Object> whoami() {
            var principal =
                    (PrincipalAuthentication)
                            SecurityContextHolder.getContext().getAuthentication();

            return Map.of("user", principal.getPrincipal().userId().toString());
        }
    }

    public static class Unprotected implements McpToolSet {
        @McpTool(name = "open", title = "Open", description = "No permission")
        public String open() {
            return "x";
        }
    }

    public static class WorkspaceWithoutPermission implements McpToolSet {
        @McpTool(name = "peek", title = "Peek", description = "Workspace but no permission")
        @PreAuthorize("@authz.isOAuthClient()")
        public String peek(@McpToolParam(description = "workspace") UUID workspaceId) {
            return "x";
        }
    }

    public static class PermissionWithoutWorkspace implements McpToolSet {
        @McpTool(name = "nowhere", title = "Nowhere", description = "Permission but no workspace")
        @PreAuthorize("@authz.can('contacts:read')")
        public String nowhere() {
            return "x";
        }
    }

    public static class Untitled implements McpToolSet {
        @McpTool(name = "untitled", description = "No title")
        @PreAuthorize("@authz.can('contacts:read')")
        public String untitled() {
            return "x";
        }
    }

    public static class CamelCase implements McpToolSet {
        @McpTool(name = "listThings", title = "List things", description = "Wrong name style")
        @PreAuthorize("@authz.can('contacts:read')")
        public String things() {
            return "x";
        }
    }

    public static class UndescribedParameter implements McpToolSet {
        @McpTool(name = "get_thing", title = "Get thing", description = "Parameter lacks text")
        @PreAuthorize("@authz.can('contacts:read')")
        public String thing(String id) {
            return id;
        }
    }

    private static final UUID WORKSPACE = UUID.randomUUID();

    private final WorkspaceRoleLookup roles = mock(WorkspaceRoleLookup.class);
    private final McpToolCatalog catalog =
            new McpToolCatalog(List.of(new Tools()), new McpToolExecutor(roles));

    @Test
    @SuppressWarnings("unchecked")
    void given_toolBeans_when_cataloged_then_permissionsAndSchemasAreDerived() {
        // GIVEN
        // WHEN
        var echo =
                catalog.specifications().stream()
                        .filter(s -> s.tool().name().equals("echo_item"))
                        .findFirst()
                        .orElseThrow();

        // THEN
        assertThat(catalog.permissions().get("echo_item"))
                .containsExactlyInAnyOrder(Permission.CONTACTS_READ, Permission.AUDIENCES_READ);
        assertThat(catalog.permissions().get("whoami")).isEmpty();
        Map<String, Object> item =
                (Map<String, Object>)
                        ((Map<String, Object>) echo.tool().inputSchema().get("properties"))
                                .get("item");
        assertThat(item.get("required")).isEqualTo(List.of("name"));
    }

    @Test
    void given_listResultAndCaller_when_called_then_resultIsWrappedAndIdentityApplied() {
        // GIVEN
        UUID user = UUID.randomUUID();
        UUID grant = UUID.randomUUID();
        PrincipalAuthentication authentication =
                new PrincipalAuthentication(LibreOutboxPrincipal.oauthConnection(user, grant));
        authentication.setDetails(
                new McpConnection(
                        user, grant, Set.of(WORKSPACE), Set.of(Permission.CONTACTS_READ)));
        when(roles.roleOf(user, WORKSPACE)).thenReturn(Optional.of(Role.OWNER));
        McpTransportContext context =
                McpTransportContext.create(Map.of(McpToolExecutor.AUTHENTICATION, authentication));

        // WHEN
        McpSchema.CallToolResult names = call("list_names", context);
        McpSchema.CallToolResult whoami = call("whoami", context);

        // THEN
        assertThat(names.isError()).isFalse();
        assertThat(names.structuredContent()).isEqualTo(Map.of("result", List.of("a", "b")));
        assertThat(whoami.structuredContent()).isEqualTo(Map.of("user", user.toString()));
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void given_noCaller_when_called_then_unauthenticatedError() {
        // GIVEN
        // WHEN
        McpSchema.CallToolResult result = call("list_names", McpTransportContext.EMPTY);

        // THEN
        assertThat(result.isError()).isTrue();
        assertThat(result.structuredContent().toString()).contains("UNAUTHENTICATED");
    }

    @Test
    void given_toolWithoutPermission_when_cataloged_then_rejected() {
        // GIVEN
        // WHEN
        // THEN
        assertThatThrownBy(() -> new McpToolCatalog(List.of(new Unprotected()), executor()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("open");
    }

    @ParameterizedTest
    @MethodSource("mismatchedWorkspaceChecks")
    void given_workspaceArgumentAndCheckDisagree_when_cataloged_then_rejected(
            McpToolSet tools, String name) {
        // GIVEN
        // WHEN
        // THEN
        assertThatThrownBy(() -> new McpToolCatalog(List.of(tools), executor()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(name)
                .hasMessageContaining("workspaceId");
    }

    static Stream<Arguments> mismatchedWorkspaceChecks() {
        return Stream.of(
                Arguments.of(new WorkspaceWithoutPermission(), "peek"),
                Arguments.of(new PermissionWithoutWorkspace(), "nowhere"));
    }

    private McpToolExecutor executor() {
        return new McpToolExecutor(roles);
    }

    private McpSchema.CallToolResult call(String name, McpTransportContext context) {
        var specification =
                catalog.specifications().stream()
                        .filter(s -> s.tool().name().equals(name))
                        .findFirst()
                        .orElseThrow();

        return specification
                .callHandler()
                .apply(
                        context,
                        McpSchema.CallToolRequest.builder(name)
                                .arguments(Map.of("workspaceId", WORKSPACE.toString()))
                                .build());
    }

    static Stream<Arguments> unpublishableTools() {
        return Stream.of(
                Arguments.of(new Untitled(), "untitled"),
                Arguments.of(new CamelCase(), "listThings"),
                Arguments.of(new UndescribedParameter(), "get_thing"));
    }

    @ParameterizedTest
    @MethodSource("unpublishableTools")
    void given_toolMissingDirectoryMetadata_when_cataloged_then_rejected(
            McpToolSet tools, String name) {
        // GIVEN
        // WHEN
        // THEN
        assertThatThrownBy(() -> new McpToolCatalog(List.of(tools), executor()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(name);
    }

    @Test
    void given_listResult_when_cataloged_then_outputSchemaWrapsItAsResult() {
        // GIVEN
        // WHEN
        var names =
                catalog.specifications().stream()
                        .filter(s -> s.tool().name().equals("list_names"))
                        .findFirst()
                        .orElseThrow();

        // THEN
        assertThat(names.tool().outputSchema()).containsEntry("type", "object");
        assertThat(names.tool().outputSchema().get("properties").toString()).contains("result");
        assertThat(names.tool().title()).isEqualTo("List names");
        assertThat(names.tool().annotations().title()).isEqualTo("List names");
    }
}
