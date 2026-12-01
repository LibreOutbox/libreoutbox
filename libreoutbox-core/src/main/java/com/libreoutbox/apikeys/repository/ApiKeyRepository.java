// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.apikeys.repository;

import com.libreoutbox.apikeys.entity.ApiKey;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** API keys. */
public interface ApiKeyRepository extends JpaRepository<ApiKey, UUID> {
    Optional<ApiKey> findByKeyHash(String keyHash);

    Optional<ApiKey> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Page<ApiKey> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    List<ApiKey> findByWorkspaceIdAndIdIn(UUID workspaceId, Collection<UUID> ids);

    /**
     * Records usage without optimistic locking, so concurrent requests with the same key never
     * fail; the condition keeps it to one write per key per granularity window.
     */
    @Modifying
    @Query(
            "update ApiKey k set k.lastUsedAt = :now where k.id = :id"
                    + " and (k.lastUsedAt is null or k.lastUsedAt < :threshold)")
    int touch(
            @Param("id") UUID id, @Param("now") Instant now, @Param("threshold") Instant threshold);

    /** Revokes every active key of a workspace in one statement. */
    @Modifying
    @Query(
            "update ApiKey k set k.revokedAt = :now where k.workspaceId = :workspaceId"
                    + " and k.revokedAt is null")
    int revokeAllOfWorkspace(@Param("workspaceId") UUID workspaceId, @Param("now") Instant now);
}
