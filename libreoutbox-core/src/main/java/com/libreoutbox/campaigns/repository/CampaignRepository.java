// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.repository;

import com.libreoutbox.campaigns.entity.Campaign;
import com.libreoutbox.campaigns.model.CampaignStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;

/**
 * Campaigns. Lookups are scoped to a workspace, except {@link #findDispatchable}, which serves the
 * dispatcher of every workspace and hands each campaign's workspace to the code that processes it.
 */
public interface CampaignRepository
        extends JpaRepository<Campaign, UUID>, JpaSpecificationExecutor<Campaign> {
    /** Lock timeout hint value for {@code SKIP LOCKED} (honoured by PostgreSQL). */
    String SKIP_LOCKED = "-2";

    Page<Campaign> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    Page<Campaign> findByWorkspaceIdAndStatus(
            UUID workspaceId, CampaignStatus status, Pageable pageable);

    Optional<Campaign> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    /** The campaign locked for the caller's transaction; serializes every status change. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Campaign> findLockedByIdAndWorkspaceId(UUID id, UUID workspaceId);

    /**
     * Sending campaigns and scheduled campaigns that are due, without a live dispatch claim,
     * locked; rows locked by another instance are skipped, so instances claim different campaigns.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED))
    @Query(
            "select c from Campaign c where (c.status = :sending"
                    + " or (c.status = :scheduled and c.scheduledAt <= :now))"
                    + " and (c.dispatchLeaseUntil is null or c.dispatchLeaseUntil < :now)"
                    + " order by c.scheduledAt asc")
    List<Campaign> findDispatchable(
            CampaignStatus sending, CampaignStatus scheduled, Instant now, Limit limit);
}
