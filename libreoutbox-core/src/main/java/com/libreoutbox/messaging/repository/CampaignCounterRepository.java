// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.repository;

import com.libreoutbox.messaging.entity.CampaignMessageCounter;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Campaign message counters; every query is scoped by workspace. */
public interface CampaignCounterRepository extends JpaRepository<CampaignMessageCounter, UUID> {
    Optional<CampaignMessageCounter> findByCampaignIdAndWorkspaceId(
            UUID campaignId, UUID workspaceId);

    /** Adds to every counter of one campaign in one statement; 0 when the row does not exist. */
    @Modifying(flushAutomatically = true)
    @Query(
            "update CampaignMessageCounter c set c.accepted = c.accepted + :accepted,"
                    + " c.sent = c.sent + :sent, c.failed = c.failed + :failed,"
                    + " c.suppressed = c.suppressed + :suppressed,"
                    + " c.cancelled = c.cancelled + :cancelled,"
                    + " c.delivered = c.delivered + :delivered, c.opened = c.opened + :opened,"
                    + " c.humanOpened = c.humanOpened + :humanOpened,"
                    + " c.clicked = c.clicked + :clicked, c.bounced = c.bounced + :bounced,"
                    + " c.complained = c.complained + :complained,"
                    + " c.unsubscribed = c.unsubscribed + :unsubscribed"
                    + " where c.campaignId = :campaignId and c.workspaceId = :workspaceId")
    int increment(
            UUID campaignId,
            UUID workspaceId,
            long accepted,
            long sent,
            long failed,
            long suppressed,
            long cancelled,
            long delivered,
            long opened,
            long humanOpened,
            long clicked,
            long bounced,
            long complained,
            long unsubscribed);
}
