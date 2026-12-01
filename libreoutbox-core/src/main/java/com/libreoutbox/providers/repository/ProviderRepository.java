// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.repository;

import com.libreoutbox.providers.entity.Provider;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * Providers; every query is scoped by workspace, except the lookup by feedback token hash, where
 * the unguessable token is the credential.
 */
public interface ProviderRepository extends JpaRepository<Provider, UUID> {
    Page<Provider> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    Optional<Provider> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    List<Provider> findByWorkspaceIdOrderByCreatedAtAscIdAsc(UUID workspaceId);

    @Query(
            "select c from Provider c"
                    + " where c.workspaceId = :workspaceId and c.defaultMarker = true")
    Optional<Provider> findDefault(UUID workspaceId);

    boolean existsByWorkspaceId(UUID workspaceId);

    /** The provider of a feedback webhook; the unguessable token hash is the credential. */
    Optional<Provider> findByFeedbackTokenHash(String feedbackTokenHash);
}
