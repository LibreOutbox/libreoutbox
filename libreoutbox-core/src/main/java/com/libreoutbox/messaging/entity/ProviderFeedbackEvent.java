// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.entity;

import com.libreoutbox.provider.api.BounceType;
import com.libreoutbox.provider.api.FeedbackType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UuidGenerator;

/**
 * A normalized provider feedback event as received (append-only; never updated). Unique per
 * provider and provider event id, which makes webhook redeliveries idempotent. It holds no
 * addresses or provider reasons.
 */
@Getter
@Entity
@Table(name = "provider_feedback_events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProviderFeedbackEvent {
    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "provider_id", nullable = false, updatable = false)
    private UUID providerId;

    @Column(name = "provider_event_id", nullable = false, updatable = false, length = 128)
    private String providerEventId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false, length = 20)
    private FeedbackType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "bounce_type", updatable = false, length = 10)
    private BounceType bounceType;

    @Column(name = "provider_message_id", updatable = false, length = 1000)
    private String providerMessageId;

    @Column(name = "message_ref", updatable = false)
    private UUID messageRef;

    @Column(name = "occurred_at", updatable = false)
    private Instant occurredAt;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @Column(updatable = false, length = 2048)
    private String url;

    @Column(nullable = false, updatable = false)
    private boolean automated;

    @Column(name = "provider_event", updatable = false, length = 50)
    private String providerEvent;

    public ProviderFeedbackEvent(
            UUID workspaceId,
            UUID providerId,
            String providerEventId,
            FeedbackType type,
            BounceType bounceType,
            String providerMessageId,
            UUID messageRef,
            Instant occurredAt,
            Instant receivedAt,
            String url,
            boolean automated,
            String providerEvent) {
        this.workspaceId = workspaceId;
        this.providerId = providerId;
        this.providerEventId = providerEventId;
        this.type = type;
        this.bounceType = bounceType;
        this.providerMessageId = providerMessageId;
        this.messageRef = messageRef;
        this.occurredAt = occurredAt;
        this.receivedAt = receivedAt;
        this.url = url;
        this.automated = automated;
        this.providerEvent = providerEvent;
    }
}
