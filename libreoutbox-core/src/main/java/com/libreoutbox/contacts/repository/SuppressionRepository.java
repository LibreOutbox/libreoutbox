// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.repository;

import com.libreoutbox.contacts.entity.Suppression;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

/** Suppressions. Every lookup is scoped to a workspace. */
public interface SuppressionRepository extends JpaRepository<Suppression, UUID> {
    Optional<Suppression> findByWorkspaceIdAndEmail(UUID workspaceId, String email);

    Optional<Suppression> findByIdAndWorkspaceIdAndSuppressedAtIsNotNull(UUID id, UUID workspaceId);

    boolean existsByWorkspaceIdAndEmailAndSuppressedAtIsNotNull(UUID workspaceId, String email);

    List<Suppression> findByWorkspaceIdAndEmailInAndSuppressedAtIsNotNull(
            UUID workspaceId, Collection<String> emails);

    /** Uncounted: suppression lists grow with bounces and complaints. */
    Slice<Suppression> findByWorkspaceIdAndSuppressedAtIsNotNull(
            UUID workspaceId, Pageable pageable);

    /** Addresses starting with the prefix (an index range scan of uq_suppressions_email). */
    Slice<Suppression> findByWorkspaceIdAndSuppressedAtIsNotNullAndEmailStartingWith(
            UUID workspaceId, String emailPrefix, Pageable pageable);
}
