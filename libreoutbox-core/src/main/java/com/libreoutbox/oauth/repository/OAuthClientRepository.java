// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.repository;

import com.libreoutbox.oauth.entity.OAuthClient;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** OAuth clients; installation-wide (not workspace data). */
public interface OAuthClientRepository extends JpaRepository<OAuthClient, UUID> {
    Optional<OAuthClient> findByClientId(String clientId);

    List<OAuthClient> findByIdIn(Collection<UUID> ids);

    /** Clients stored before the cutoff that never obtained a grant (index on created_at). */
    @Query(
            "select c.id from OAuthClient c where c.createdAt < :cutoff"
                    + " and not exists (select g.id from OAuthGrant g where g.clientId = c.id)")
    List<UUID> findUnusedIds(@Param("cutoff") Instant cutoff, Pageable pageable);

    @Modifying
    @Query("delete from OAuthClient c where c.id in :ids")
    int deleteByIds(@Param("ids") Collection<UUID> ids);

    /** Records use at most once per granularity without optimistic locking. */
    @Modifying
    @Query(
            "update OAuthClient c set c.lastUsedAt = :now where c.id = :id"
                    + " and (c.lastUsedAt is null or c.lastUsedAt < :threshold)")
    int touch(
            @Param("id") UUID id, @Param("now") Instant now, @Param("threshold") Instant threshold);
}
