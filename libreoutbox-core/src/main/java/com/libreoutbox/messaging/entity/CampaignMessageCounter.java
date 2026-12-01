// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Delivery and engagement counts of one campaign's messages, updated by increments instead of
 * counting messages for every report.
 */
@Getter
@Entity
@Table(name = "campaign_message_counters")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CampaignMessageCounter {
    @Id
    @Column(name = "campaign_id")
    private UUID campaignId;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(nullable = false)
    private long accepted;

    @Column(nullable = false)
    private long sent;

    @Column(nullable = false)
    private long failed;

    @Column(nullable = false)
    private long suppressed;

    @Column(nullable = false)
    private long cancelled;

    @Column(nullable = false)
    private long delivered;

    @Column(nullable = false)
    private long opened;

    @Column(name = "human_opened", nullable = false)
    private long humanOpened;

    @Column(nullable = false)
    private long clicked;

    @Column(nullable = false)
    private long bounced;

    @Column(nullable = false)
    private long complained;

    @Column(nullable = false)
    private long unsubscribed;

    public CampaignMessageCounter(UUID campaignId, UUID workspaceId) {
        this.campaignId = campaignId;
        this.workspaceId = workspaceId;
    }
}
