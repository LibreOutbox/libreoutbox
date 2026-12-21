// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.messaging.model.MessageContent;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.model.TrackingMode;
import com.libreoutbox.templates.model.TemplateCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One outbound email to one recipient. It stores what to render (the template revision pinned at
 * acceptance and the render data), not the rendered bodies: the delivery worker renders messages in
 * batches right before sending and keeps only the subject, tracked links and token hashes. Sent
 * messages keep their render data until the content retention clears it, so their content can be
 * previewed by rendering the same revision again. Pending work lives in {@link DeliveryQueueEntry},
 * so this row is written at acceptance and when the message becomes final. State changes go through
 * the named transition methods.
 */
@Getter
@Entity
@Table(name = "messages")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Message extends WorkspaceScopedEntity {
    @Column(name = "contact_id")
    private UUID contactId;

    @Column(length = 320)
    private String recipient;

    @Column(name = "template_id")
    private UUID templateId;

    @Column(name = "template_revision_id")
    private UUID templateRevisionId;

    @Column(name = "template_key", nullable = false, length = 100)
    private String templateKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TemplateCategory category;

    @Column(name = "provider_id")
    private UUID providerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MessageOrigin origin;

    @Column(name = "origin_ref", length = 200)
    private String originRef;

    @Column(name = "campaign_id")
    private UUID campaignId;

    @Column(name = "idempotency_key", length = 200)
    private String idempotencyKey;

    @Column(name = "expires_at")
    private Instant expiresAt;

    public void expireAt(Instant deadline) {
        this.expiresAt = deadline;
    }

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(length = 2000)
    private String subject;

    @Convert(converter = RenderDataConverter.class)
    @Column(name = "render_data", length = 262_144)
    private Map<String, Object> renderData;

    @Convert(converter = LinkListConverter.class)
    @Column(length = 524_288)
    private List<String> links;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MessageStatus status;

    @Column(nullable = false)
    private int priority;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "provider_message_id", length = 1000)
    private String providerMessageId;

    @Column(name = "error_code", length = 100)
    private String errorCode;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "tracking_token_hash", length = 64)
    private String trackingTokenHash;

    @Column(name = "unsubscribe_token_hash", length = 64)
    private String unsubscribeTokenHash;

    @Column(name = "first_opened_at")
    private Instant firstOpenedAt;

    @Column(name = "first_clicked_at")
    private Instant firstClickedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "open_tracking", nullable = false, length = 20)
    private TrackingMode openTracking = TrackingMode.NONE;

    @Enumerated(EnumType.STRING)
    @Column(name = "click_tracking", nullable = false, length = 20)
    private TrackingMode clickTracking = TrackingMode.NONE;

    /**
     * A new message for a contact; content and status are set by {@link #queue} or {@link
     * #suppress}.
     */
    public Message(
            UUID workspaceId,
            UUID contactId,
            String recipient,
            MessageOrigin origin,
            String originRef,
            UUID campaignId,
            UUID providerId,
            int priority) {
        super(workspaceId);
        this.contactId = contactId;
        this.recipient = recipient;
        this.origin = origin;
        this.originRef = originRef;
        this.campaignId = campaignId;
        this.providerId = providerId;
        this.priority = priority;
    }

    /** Records which template revision the message uses. */
    public void useTemplate(
            UUID templateId,
            UUID templateRevisionId,
            String templateKey,
            TemplateCategory category) {
        this.templateId = templateId;
        this.templateRevisionId = templateRevisionId;
        this.templateKey = templateKey;
        this.category = category;
    }

    /** Records how the message's opens and clicks are tracked (decided when it is accepted). */
    public void useTracking(TrackingMode opens, TrackingMode clicks) {
        this.openTracking = opens;
        this.clickTracking = clicks;
    }

    public void identify(String idempotencyKey, String requestHash) {
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
    }

    /** Accepts the message for delivery as soon as possible; it is rendered when it is sent. */
    public void queue(Map<String, Object> renderData, Instant now) {
        this.renderData = renderData;
        this.status = MessageStatus.QUEUED;
        this.nextAttemptAt = now;
    }

    /** Stores the message without content as not sendable. */
    public void suppress(String reason) {
        finish(MessageStatus.SUPPRESSED, reason);
    }

    /** Keeps what was rendered for this message: the subject, tracked links and token hashes. */
    public void useContent(MessageContent content) {
        this.subject = content.subject();
        this.links = content.links().isEmpty() ? null : List.copyOf(content.links());
        this.trackingTokenHash = content.trackingTokenHash();
        this.unsubscribeTokenHash = content.unsubscribeTokenHash();
    }

    public void markSent(String providerMessageId, Instant sentAt, int attempts) {
        this.providerMessageId = providerMessageId;
        this.sentAt = sentAt;
        this.attempts = attempts;
        finish(MessageStatus.SENT, null);
    }

    /** Records a temporary failure; the message stays queued until {@code nextAttemptAt}. */
    public void retryAt(Instant nextAttemptAt, String errorCode, int attempts) {
        this.status = MessageStatus.QUEUED;
        this.nextAttemptAt = nextAttemptAt;
        this.errorCode = errorCode;
        this.attempts = attempts;
    }

    public void fail(String errorCode, int attempts) {
        this.attempts = attempts;
        finish(MessageStatus.FAILED, errorCode);
    }

    public void cancel(String errorCode) {
        finish(MessageStatus.CANCELLED, errorCode);
    }

    /** Records an error reported by provider feedback after the message was sent. */
    public void recordProviderError(String errorCode) {
        this.errorCode = errorCode;
    }

    /** Records the first open; returns whether this was the first one. */
    public boolean markOpened(Instant at) {
        if (firstOpenedAt != null) {
            return false;
        }

        firstOpenedAt = at;

        return true;
    }

    /** Records the first click; returns whether this was the first one. */
    public boolean markClicked(Instant at) {
        if (firstClickedAt != null) {
            return false;
        }

        firstClickedAt = at;

        return true;
    }

    private void finish(MessageStatus status, String errorCode) {
        this.status = status;
        this.errorCode = errorCode;
        this.nextAttemptAt = null;

        // Render data may contain personal data. A sent message keeps it so its content can be
        // previewed (re-rendered without tracking) until MessageRetention clears it after
        // libreoutbox.delivery.content-retention; messages that were never sent drop it now.
        if (status != MessageStatus.SENT) {
            this.renderData = null;
        }
    }

    @Override
    public String toString() {
        return "Message[id=" + getId() + ", status=" + status + "]";
    }
}
