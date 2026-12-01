// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.repository;

import com.libreoutbox.templates.entity.PartialReference;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Direct partial references of template drafts and partials; scoped by workspace. */
public interface PartialReferenceRepository extends JpaRepository<PartialReference, UUID> {
    boolean existsByWorkspaceIdAndPartialName(UUID workspaceId, String partialName);

    /** Templates and partials using a partial, by name (bounded by the page). */
    List<PartialReference> findByWorkspaceIdAndPartialNameOrderBySourceNameAsc(
            UUID workspaceId, String partialName, Pageable pageable);

    List<PartialReference> findByWorkspaceIdAndSourceId(UUID workspaceId, UUID sourceId);

    @Modifying
    @Query(
            "update PartialReference r set r.sourceName = :name"
                    + " where r.workspaceId = :workspaceId and r.sourceId = :sourceId")
    int renameSource(
            @Param("workspaceId") UUID workspaceId,
            @Param("sourceId") UUID sourceId,
            @Param("name") String name);
}
