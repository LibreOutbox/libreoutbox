// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.entity;

import com.libreoutbox.campaigns.model.RecipientSkipReason;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A contact captured as a recipient of a campaign. The email address is not copied: it is looked up
 * from the contact, so erasing the contact leaves only an anonymous row.
 */
@Getter
@Entity
@Table(name = "campaign_recipients")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CampaignRecipient extends WorkspaceScopedEntity {
    @Column(name = "campaign_id", nullable = false, updatable = false)
    private UUID campaignId;

    @Column(name = "contact_id")
    private UUID contactId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RecipientStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "skip_reason", length = 40)
    private RecipientSkipReason skipReason;

    @Column(name = "message_id")
    private UUID messageId;

    @Column(name = "queued_at")
    private Instant queuedAt;

    public CampaignRecipient(UUID workspaceId, UUID campaignId, UUID contactId) {
        super(workspaceId);
        this.campaignId = campaignId;
        this.contactId = contactId;
        this.status = RecipientStatus.PENDING;
    }

    public void queue(UUID messageId, Instant now) {
        this.status = RecipientStatus.QUEUED;
        this.messageId = messageId;
        this.queuedAt = now;
    }

    /** Skips the recipient; {@code messageId} is the suppressed message, if one was stored. */
    public void skip(RecipientSkipReason reason, UUID messageId) {
        this.status = RecipientStatus.SKIPPED;
        this.skipReason = reason;
        this.messageId = messageId;
    }
}
