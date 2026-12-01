// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.repository;

import com.libreoutbox.workspaces.entity.Invitation;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Invitations, scoped by workspace except for token lookups during acceptance. */
public interface InvitationRepository extends JpaRepository<Invitation, UUID> {
    Optional<Invitation> findByTokenHash(String tokenHash);

    Optional<Invitation> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    /** Pending invitations: neither accepted, revoked nor expired. */
    Page<Invitation> findByWorkspaceIdAndAcceptedAtIsNullAndRevokedAtIsNullAndExpiresAtAfter(
            UUID workspaceId, Instant now, Pageable pageable);
}
