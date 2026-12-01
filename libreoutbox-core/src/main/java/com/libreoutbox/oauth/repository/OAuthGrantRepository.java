// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.repository;

import com.libreoutbox.oauth.entity.OAuthGrant;
import com.libreoutbox.oauth.model.GrantRevocationReason;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Grants; every query for dashboard listings is scoped to a user or, through the grant's workspaces
 * ({@code oauth_grant_workspaces}), to a workspace.
 */
public interface OAuthGrantRepository
        extends JpaRepository<OAuthGrant, UUID>, JpaSpecificationExecutor<OAuthGrant> {
    String IN_WORKSPACE =
            " exists (select w from OAuthGrantWorkspace w where w.key.grantId = g.id"
                    + " and w.key.workspaceId = :workspaceId)";
    String ACTIVE = " g.revokedAt is null and g.expiresAt > :now";

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from OAuthGrant g where g.id = :id")
    Optional<OAuthGrant> findLockedById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from OAuthGrant g where g.id = :id and g.userId = :userId")
    Optional<OAuthGrant> findLockedByIdAndUserId(
            @Param("id") UUID id, @Param("userId") UUID userId);

    @Query("select g from OAuthGrant g where g.id = :id and" + ACTIVE + " and" + IN_WORKSPACE)
    Optional<OAuthGrant> findActiveInWorkspace(
            @Param("id") UUID id,
            @Param("workspaceId") UUID workspaceId,
            @Param("now") Instant now);

    @Query("select g from OAuthGrant g where g.userId = :userId and" + ACTIVE)
    Page<OAuthGrant> findActiveOfUser(
            @Param("userId") UUID userId, @Param("now") Instant now, Pageable pageable);

    /** The user's active grants of a client, newest first (normally at most one). */
    @Query(
            "select g from OAuthGrant g where g.userId = :userId and g.clientId = :clientId and"
                    + ACTIVE
                    + " order by g.createdAt desc")
    List<OAuthGrant> findActiveOfUserAndClient(
            @Param("userId") UUID userId,
            @Param("clientId") UUID clientId,
            @Param("now") Instant now);

    /** Ids of active grants with access to the workspace, one bounded batch at a time. */
    @Query(
            "select g.id from OAuthGrant g where"
                    + ACTIVE
                    + " and"
                    + IN_WORKSPACE
                    + " order by g.id")
    List<UUID> findActiveIdsInWorkspace(
            @Param("workspaceId") UUID workspaceId, @Param("now") Instant now, Pageable pageable);

    /** Those of the grants that have no workspace left. */
    @Query(
            "select g.id from OAuthGrant g where g.id in :ids and not exists (select w from"
                    + " OAuthGrantWorkspace w where w.key.grantId = g.id)")
    List<UUID> findIdsWithoutWorkspaces(@Param("ids") Collection<UUID> ids);

    /** Revokes the grants that are not revoked yet, in one statement. */
    @Modifying
    @Query(
            "update OAuthGrant g set g.revokedAt = :now, g.revokedReason = :reason,"
                    + " g.version = g.version + 1 where g.id in :ids and g.revokedAt is null")
    int revokeAll(
            @Param("ids") Collection<UUID> ids,
            @Param("now") Instant now,
            @Param("reason") GrantRevocationReason reason);

    /** Active grants of one client with access to the workspace. */
    @Query(
            "select g from OAuthGrant g where g.clientId = :clientId and"
                    + ACTIVE
                    + " and"
                    + IN_WORKSPACE)
    List<OAuthGrant> findActiveOfClientInWorkspace(
            @Param("workspaceId") UUID workspaceId,
            @Param("clientId") UUID clientId,
            @Param("now") Instant now);

    /** Active grants with access to the workspace per client: client id, grant count, last use. */
    @Query(
            "select g.clientId, count(g), max(g.lastUsedAt) from OAuthGrant g where"
                    + ACTIVE
                    + " and"
                    + IN_WORKSPACE
                    + " group by g.clientId")
    List<Object[]> summarizeActiveByClient(
            @Param("workspaceId") UUID workspaceId, @Param("now") Instant now);

    /** Records use at most once per granularity without optimistic locking. */
    @Modifying
    @Query(
            "update OAuthGrant g set g.lastUsedAt = :now where g.id = :id"
                    + " and (g.lastUsedAt is null or g.lastUsedAt < :threshold)")
    int touch(
            @Param("id") UUID id, @Param("now") Instant now, @Param("threshold") Instant threshold);

    /** Ended grants (revoked or expired) older than the cutoff. */
    @Modifying
    @Query(
            "delete from OAuthGrant g where g.expiresAt < :cutoff"
                    + " or (g.revokedAt is not null and g.revokedAt < :cutoff)")
    int deleteEnded(@Param("cutoff") Instant cutoff);
}
