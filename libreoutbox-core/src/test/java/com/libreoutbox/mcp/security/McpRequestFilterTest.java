// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.error.ErrorResponses;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import com.libreoutbox.common.web.FixedWindowRateLimiter;
import com.libreoutbox.mcp.config.McpResource;
import com.libreoutbox.mcp.config.McpTestProperties;
import com.libreoutbox.mcp.model.McpConnection;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class McpRequestFilterTest {
    private static final UUID USER = UUID.randomUUID();
    private static final UUID GRANTED = UUID.randomUUID();

    private final WorkspaceRoleLookup roles = mock(WorkspaceRoleLookup.class);
    private final McpRequestFilter filter =
            new McpRequestFilter(
                    new FixedWindowRateLimiter(10, Duration.ofMinutes(1), 10, Clock.systemUTC()),
                    () -> Map.of("create_contact", Set.of(Permission.CONTACTS_WRITE)),
                    roles,
                    new McpResource(properties(), McpTestProperties.defaults()),
                    mock(ErrorResponses.class),
                    1024);

    @Test
    void given_scopeMissingButRoleInTheWorkspaceAllows_when_missingScopes_then_scopeIsChallenged() {
        // GIVEN
        when(roles.roleOf(USER, GRANTED)).thenReturn(Optional.of(Role.EDITOR));

        // WHEN
        Set<Permission> missing =
                filter.missingScopes(
                        connection(Set.of(Permission.CONTACTS_READ)),
                        call("create_contact", GRANTED));

        // THEN
        assertThat(missing).containsExactly(Permission.CONTACTS_WRITE);
    }

    @Test
    void given_roleLacksPermission_when_missingScopes_then_noChallenge() {
        // GIVEN
        when(roles.roleOf(USER, GRANTED)).thenReturn(Optional.of(Role.VIEWER));

        // WHEN
        Set<Permission> missing =
                filter.missingScopes(
                        connection(Set.of(Permission.CONTACTS_READ)),
                        call("create_contact", GRANTED));

        // THEN
        assertThat(missing).isEmpty();
    }

    @Test
    void given_workspaceNotGrantedOrNotMember_when_missingScopes_then_noChallenge() {
        // GIVEN
        UUID other = UUID.randomUUID();
        when(roles.roleOf(USER, other)).thenReturn(Optional.of(Role.OWNER));
        when(roles.roleOf(USER, GRANTED)).thenReturn(Optional.empty());
        var connection = connection(Set.of());

        // WHEN
        // THEN
        assertThat(filter.missingScopes(connection, call("create_contact", other))).isEmpty();
        assertThat(filter.missingScopes(connection, call("create_contact", GRANTED))).isEmpty();
        assertThat(filter.missingScopes(connection, call("create_contact", null))).isEmpty();
    }

    @Test
    void given_otherMessages_when_missingScopes_then_noChallenge() {
        // GIVEN
        when(roles.roleOf(USER, GRANTED)).thenReturn(Optional.of(Role.OWNER));
        var connection = connection(Set.of());

        // WHEN
        // THEN
        assertThat(
                        filter.missingScopes(
                                connection,
                                "{\"method\":\"tools/list\"}".getBytes(StandardCharsets.UTF_8)))
                .isEmpty();
        assertThat(filter.missingScopes(connection, "not json".getBytes(StandardCharsets.UTF_8)))
                .isEmpty();
        assertThat(filter.missingScopes(connection, call("unknown_tool", GRANTED))).isEmpty();
    }

    @Test
    void given_resource_when_buildingChallenges_then_metadataUrlIsNamed() {
        // GIVEN
        McpResource resource = new McpResource(properties(), McpTestProperties.defaults());

        // WHEN
        String challenge = resource.insufficientScopeChallenge("contacts:write");

        // THEN
        assertThat(challenge)
                .contains("error=\"insufficient_scope\"")
                .contains("scope=\"contacts:write\"");
        assertThat(resource.unauthorizedChallenge(false))
                .isEqualTo(
                        "Bearer resource_metadata=\"https://api.example.com/.well-known/oauth-protected-resource/mcp\"");
        assertThat(resource.uri()).isEqualTo("https://api.example.com/mcp");
    }

    private static McpConnection connection(Set<Permission> scopes) {
        return new McpConnection(USER, UUID.randomUUID(), Set.of(GRANTED), scopes);
    }

    private static byte[] call(String tool, UUID workspaceId) {
        String arguments = workspaceId == null ? "{}" : "{\"workspaceId\":\"" + workspaceId + "\"}";

        return ("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\""
                        + tool
                        + "\",\"arguments\":"
                        + arguments
                        + "}}")
                .getBytes(StandardCharsets.UTF_8);
    }

    private static LibreOutboxProperties properties() {
        return new Binder(
                        new MapConfigurationPropertySource(
                                Map.of("libreoutbox.public-url", "https://api.example.com/")))
                .bind("libreoutbox", Bindable.of(LibreOutboxProperties.class))
                .get();
    }
}
