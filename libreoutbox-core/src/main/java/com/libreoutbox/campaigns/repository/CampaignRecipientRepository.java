// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.repository;

import com.libreoutbox.campaigns.entity.CampaignRecipient;
import com.libreoutbox.campaigns.model.RecipientSkipReason;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.campaigns.model.RecipientStatusCount;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Captured campaign recipients. Every lookup is scoped to a workspace. */
public interface CampaignRecipientRepository
        extends JpaRepository<CampaignRecipient, UUID>,
                JpaSpecificationExecutor<CampaignRecipient> {
    Optional<CampaignRecipient> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Page<CampaignRecipient> findByWorkspaceIdAndCampaignId(
            UUID workspaceId, UUID campaignId, Pageable pageable);

    Page<CampaignRecipient> findByWorkspaceIdAndCampaignIdAndStatus(
            UUID workspaceId, UUID campaignId, RecipientStatus status, Pageable pageable);

    /** Recipients in capture order, for dispatching. */
    List<CampaignRecipient> findByWorkspaceIdAndCampaignIdAndStatusOrderByIdAsc(
            UUID workspaceId, UUID campaignId, RecipientStatus status, Limit limit);

    boolean existsByWorkspaceIdAndCampaignIdAndStatus(
            UUID workspaceId, UUID campaignId, RecipientStatus status);

    /** Messages queued for the campaign since {@code since} (pacing window). */
    long countByWorkspaceIdAndCampaignIdAndQueuedAtGreaterThanEqual(
            UUID workspaceId, UUID campaignId, Instant since);

    /** Skipped recipients without a stored (suppressed) message. */
    long countByWorkspaceIdAndCampaignIdAndStatusAndMessageIdIsNull(
            UUID workspaceId, UUID campaignId, RecipientStatus status);

    @Query(
            "select new com.libreoutbox.campaigns.model.RecipientStatusCount(r.status, count(r))"
                    + " from CampaignRecipient r where r.workspaceId = :workspaceId"
                    + " and r.campaignId = :campaignId group by r.status")
    List<RecipientStatusCount> countByStatus(UUID workspaceId, UUID campaignId);

    /** Moves every recipient of the campaign in status {@code from} to {@code to}. */
    @Modifying
    @Query(
            "update CampaignRecipient r set r.status = :to, r.version = r.version + 1"
                    + " where r.workspaceId = :workspaceId and r.campaignId = :campaignId"
                    + " and r.status = :from")
    int transition(UUID workspaceId, UUID campaignId, RecipientStatus from, RecipientStatus to);

    /** Skips an erased contact's pending recipients in every campaign. */
    @Modifying
    @Query(
            "update CampaignRecipient r set r.status = :skipped, r.skipReason = :reason,"
                    + " r.version = r.version + 1"
                    + " where r.workspaceId = :workspaceId and r.contactId = :contactId"
                    + " and r.status = :pending")
    int skipPendingForContact(
            UUID workspaceId,
            UUID contactId,
            RecipientSkipReason reason,
            RecipientStatus pending,
            RecipientStatus skipped);

    /** Removes the contact reference of an erased contact (GDPR erasure). */
    @Modifying
    @Query(
            "update CampaignRecipient r set r.contactId = null, r.version = r.version + 1"
                    + " where r.workspaceId = :workspaceId and r.contactId = :contactId")
    int eraseContact(UUID workspaceId, UUID contactId);
}
