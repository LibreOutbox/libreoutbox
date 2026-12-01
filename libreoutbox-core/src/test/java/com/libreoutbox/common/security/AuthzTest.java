// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.core.context.SecurityContextHolder;

class AuthzTest {
    private static final UUID USER = UUID.randomUUID();
    private static final UUID WORKSPACE = UUID.randomUUID();

    private final WorkspaceRoleLookup roles = mock(WorkspaceRoleLookup.class);
    private final Authz authz = new Authz(roles);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void given_editorInWorkspace_when_can_then_onlyEditorPermissionsAreGranted() {
        // GIVEN
        authenticate(LibreOutboxPrincipal.user(USER).inWorkspace(WORKSPACE, Role.EDITOR));

        // WHEN
        boolean write = authz.can("contacts:write");
        boolean manage = authz.can("providers:manage");

        // THEN
        assertThat(write).isTrue();
        assertThat(manage).isFalse();
    }

    @Test
    void given_noWorkspaceSelected_when_can_then_workspaceRequired() {
        // GIVEN
        authenticate(LibreOutboxPrincipal.user(USER));

        // WHEN
        // THEN
        assertThatThrownBy(() -> authz.can("contacts:read"))
                .isInstanceOf(ApiException.class)
                .satisfies(error ->
                        assertThat(((ApiException) error).code())
                                .isEqualTo(ErrorCode.WORKSPACE_REQUIRED));
    }

    @Test
    void given_unknownPermission_when_can_then_programmingErrorIsRaised() {
        // GIVEN
        authenticate(LibreOutboxPrincipal.user(USER).inWorkspace(WORKSPACE, Role.OWNER));

        // WHEN
        // THEN
        assertThatThrownBy(() -> authz.can("contacts:delete-all"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void given_userAndWorkspaceRole_when_canIn_then_roleDecides() {
        // GIVEN
        authenticate(LibreOutboxPrincipal.user(USER));
        when(roles.roleOf(USER, WORKSPACE)).thenReturn(Optional.of(Role.VIEWER));

        // WHEN
        boolean read = authz.canIn(WORKSPACE, "workspace:read");
        boolean manage = authz.canIn(WORKSPACE, "members:manage");
        boolean other = authz.canIn(UUID.randomUUID(), "workspace:read");

        // THEN
        assertThat(read).isTrue();
        assertThat(manage).isFalse();
        assertThat(other).isFalse();
    }

    @Test
    void given_apiKey_when_canIn_then_onlyItsOwnWorkspaceAndScopes() {
        // GIVEN
        authenticate(
                new LibreOutboxPrincipal(
                        PrincipalType.API_KEY,
                        USER,
                        UUID.randomUUID(),
                        WORKSPACE,
                        null,
                        Set.of(Permission.WORKSPACE_READ)));

        // WHEN
        boolean own = authz.canIn(WORKSPACE, "workspace:read");
        boolean foreign = authz.canIn(UUID.randomUUID(), "workspace:read");
        boolean isUser = authz.isUser();

        // THEN
        assertThat(own).isTrue();
        assertThat(foreign).isFalse();
        assertThat(isUser).isFalse();
    }

    @Test
    void given_anonymous_when_isUser_then_false() {
        // WHEN
        boolean isUser = authz.isUser();

        // THEN
        assertThat(isUser).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "OWNER,OWNER,true",
        "OWNER,ADMIN,true",
        "ADMIN,OWNER,false",
        "ADMIN,EDITOR,true",
        "EDITOR,VIEWER,false",
        "VIEWER,VIEWER,false"
    })
    void given_roles_when_canAssign_then_hierarchyApplies(
            Role actor, Role target, boolean expected) {
        // WHEN
        boolean result = actor.canAssign(target);

        // THEN
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void given_roles_when_permissionsCompared_then_eachRoleIsASupersetOfTheNext() {
        // WHEN
        Set<Permission> owner = Role.OWNER.permissions();

        // THEN
        assertThat(owner).containsAll(Role.ADMIN.permissions());
        assertThat(Role.ADMIN.permissions())
                .containsAll(Role.EDITOR.permissions())
                .doesNotContain(Permission.WORKSPACE_DELETE);
        assertThat(Role.EDITOR.permissions())
                .containsAll(Role.VIEWER.permissions())
                .doesNotContain(Permission.API_KEYS_MANAGE);
        assertThat(Permission.fromValue("contacts:read")).contains(Permission.CONTACTS_READ);
        assertThat(Permission.fromValue("nope")).isEmpty();
    }

    private static void authenticate(LibreOutboxPrincipal principal) {
        SecurityContextHolder.getContext()
                .setAuthentication(new PrincipalAuthentication(principal));
    }
}
