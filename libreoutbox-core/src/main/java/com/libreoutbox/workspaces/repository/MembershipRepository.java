// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.repository;

import com.libreoutbox.common.security.Role;
import com.libreoutbox.workspaces.entity.Membership;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Memberships, always queried within a workspace or for one user. */
public interface MembershipRepository extends JpaRepository<Membership, UUID> {
    Optional<Membership> findByWorkspaceIdAndUserId(UUID workspaceId, UUID userId);

    Page<Membership> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    List<Membership> findByUserId(UUID userId);

    long countByWorkspaceIdAndRole(UUID workspaceId, Role role);

    long countByUserIdAndRole(UUID userId, Role role);
}
