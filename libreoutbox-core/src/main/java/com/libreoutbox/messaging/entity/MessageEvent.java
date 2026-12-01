// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.messaging.model.EventSource;
import com.libreoutbox.messaging.model.MessageEventType;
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
 * A lifecycle or engagement event of a message. Kept for statistics after the message content is
 * cleared; the contact reference is removed when the contact is erased.
 */
@Getter
@Entity
@Table(name = "message_events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MessageEvent extends WorkspaceScopedEntity {
    @Column(name = "message_id", nullable = false, updatable = false)
    private UUID messageId;

    @Column(name = "contact_id")
    private UUID contactId;

    @Column(name = "campaign_id", updatable = false)
    private UUID campaignId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false, length = 20)
    private MessageEventType type;

    @Column(nullable = false, updatable = false)
    private boolean automated;

    @Column(updatable = false, length = 2048)
    private String url;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private EventSource source;

    public MessageEvent(
            Message message,
            MessageEventType type,
            boolean automated,
            String url,
            Instant occurredAt,
            EventSource source) {
        super(message.getWorkspaceId());
        this.messageId = message.getId();
        this.contactId = message.getContactId();
        this.campaignId = message.getCampaignId();
        this.type = type;
        this.automated = automated;
        this.url = url;
        this.occurredAt = occurredAt;
        this.source = source;
    }
}
