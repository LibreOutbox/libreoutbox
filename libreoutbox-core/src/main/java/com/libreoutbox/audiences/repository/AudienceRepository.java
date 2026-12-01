// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.repository;

import com.libreoutbox.audiences.entity.Audience;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** Audiences. Every lookup is scoped to a workspace. */
public interface AudienceRepository
        extends JpaRepository<Audience, UUID>, JpaSpecificationExecutor<Audience> {
    Optional<Audience> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Optional<Audience> findByWorkspaceIdAndKey(UUID workspaceId, String key);

    boolean existsByWorkspaceIdAndKey(UUID workspaceId, String key);

    boolean existsByWorkspaceIdAndKeyAndIdNot(UUID workspaceId, String key, UUID id);

    Page<Audience> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    Page<Audience> findByWorkspaceIdAndArchivedAtIsNull(UUID workspaceId, Pageable pageable);
}
