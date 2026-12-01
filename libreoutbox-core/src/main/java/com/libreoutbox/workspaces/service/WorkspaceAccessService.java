// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.service;

import com.libreoutbox.common.security.Role;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import com.libreoutbox.workspaces.entity.Membership;
import com.libreoutbox.workspaces.repository.MembershipRepository;
import com.libreoutbox.workspaces.repository.WorkspaceRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Resolves members' roles; deleted workspaces grant nothing. */
@Service
@RequiredArgsConstructor
public class WorkspaceAccessService implements WorkspaceRoleLookup {
    private final MembershipRepository memberships;
    private final WorkspaceRepository workspaces;

    @Override
    @Transactional(readOnly = true)
    public Optional<Role> roleOf(UUID userId, UUID workspaceId) {
        if (workspaces.findByIdAndDeletedAtIsNull(workspaceId).isEmpty()) {
            return Optional.empty();
        }

        return memberships.findByWorkspaceIdAndUserId(workspaceId, userId).map(Membership::getRole);
    }
}
