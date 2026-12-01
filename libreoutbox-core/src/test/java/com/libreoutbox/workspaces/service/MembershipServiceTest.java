// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.directory.UserDirectory;
import com.libreoutbox.common.directory.UserDirectory.UserSummary;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.workspaces.entity.Membership;
import com.libreoutbox.workspaces.repository.MembershipRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MembershipServiceTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID ACTOR = UUID.randomUUID();
    private static final UUID TARGET = UUID.randomUUID();

    @Mock private MembershipRepository memberships;
    @Mock private UserDirectory users;
    @Mock private WorkspaceService workspaces;
    @Mock private AuditService audit;

    private MembershipService service() {
        return new MembershipService(memberships, users, workspaces, audit);
    }

    @Test
    void given_twoOwners_when_changeRoleDemotesOne_then_workspaceIsLockedBeforeOwnersAreCounted() {
        // GIVEN
        Membership target = new Membership(WORKSPACE, TARGET, Role.OWNER);
        when(memberships.findByWorkspaceIdAndUserId(WORKSPACE, ACTOR))
                .thenReturn(Optional.of(new Membership(WORKSPACE, ACTOR, Role.OWNER)));
        when(memberships.findByWorkspaceIdAndUserId(WORKSPACE, TARGET))
                .thenReturn(Optional.of(target));
        when(memberships.countByWorkspaceIdAndRole(WORKSPACE, Role.OWNER)).thenReturn(2L);
        when(users.find(TARGET))
                .thenReturn(Optional.of(new UserSummary(TARGET, "b@example.com", "B", true)));

        // WHEN
        service().changeRole(WORKSPACE, ACTOR, TARGET, Role.ADMIN);

        // THEN
        assertThat(target.getRole()).isEqualTo(Role.ADMIN);
        InOrder order = inOrder(workspaces, memberships);
        order.verify(workspaces).lockActive(WORKSPACE);
        order.verify(memberships).countByWorkspaceIdAndRole(WORKSPACE, Role.OWNER);
    }

    @Test
    void given_lastOwner_when_removeThemselves_then_conflictAfterLockingTheWorkspace() {
        // GIVEN
        when(memberships.findByWorkspaceIdAndUserId(WORKSPACE, ACTOR))
                .thenReturn(Optional.of(new Membership(WORKSPACE, ACTOR, Role.OWNER)));
        when(memberships.countByWorkspaceIdAndRole(WORKSPACE, Role.OWNER)).thenReturn(1L);

        // WHEN
        // THEN
        assertThatThrownBy(() -> service().remove(WORKSPACE, ACTOR, ACTOR))
                .isInstanceOf(ApiException.class);
        verify(workspaces).lockActive(WORKSPACE);
        verify(memberships, never()).delete(any());
    }
}
