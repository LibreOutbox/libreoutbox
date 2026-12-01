// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.repository;

import com.libreoutbox.sequences.entity.SequenceVersion;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Published sequence versions; every query is scoped by workspace. */
public interface SequenceVersionRepository extends JpaRepository<SequenceVersion, UUID> {
    Optional<SequenceVersion> findFirstByWorkspaceIdAndSequenceIdOrderByVersionNumberDesc(
            UUID workspaceId, UUID sequenceId);

    Page<SequenceVersion> findByWorkspaceIdAndSequenceId(
            UUID workspaceId, UUID sequenceId, Pageable pageable);

    Optional<SequenceVersion> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    List<SequenceVersion> findByWorkspaceIdAndIdIn(UUID workspaceId, Collection<UUID> ids);
}
