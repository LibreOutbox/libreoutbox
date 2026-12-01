// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.repository;

import com.libreoutbox.templates.entity.Partial;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

/** Template partials; every query is scoped by workspace. */
public interface PartialRepository extends JpaRepository<Partial, UUID> {
    Page<Partial> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    Optional<Partial> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    /** The partials with the given keys (bounded by the caller: at most one level of a graph). */
    List<Partial> findByWorkspaceIdAndKeyIn(UUID workspaceId, Collection<String> keys);

    boolean existsByWorkspaceIdAndKey(UUID workspaceId, String key);

    /** Locks the partial row so concurrent revisions and deletions are serialized. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Partial> findForUpdateByIdAndWorkspaceId(UUID id, UUID workspaceId);
}
