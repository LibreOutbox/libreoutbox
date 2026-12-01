// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.repository;

import com.libreoutbox.templates.entity.PartialRevision;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Partial revisions; every query is scoped by workspace. */
public interface PartialRevisionRepository extends JpaRepository<PartialRevision, UUID> {
    Page<PartialRevision> findByWorkspaceIdAndPartialId(
            UUID workspaceId, UUID partialId, Pageable pageable);

    Optional<PartialRevision> findByIdAndWorkspaceIdAndPartialId(
            UUID id, UUID workspaceId, UUID partialId);

    /** The pinned revisions of a template revision (at most 100). */
    List<PartialRevision> findByWorkspaceIdAndIdIn(UUID workspaceId, Collection<UUID> ids);
}
