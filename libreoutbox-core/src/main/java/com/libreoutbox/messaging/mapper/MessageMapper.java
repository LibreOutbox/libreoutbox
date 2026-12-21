// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.mapper;

import com.libreoutbox.messaging.api.dto.DeliveryAttemptResponse;
import com.libreoutbox.messaging.api.dto.MessageEventResponse;
import com.libreoutbox.messaging.api.dto.MessageResponse;
import com.libreoutbox.messaging.entity.DeliveryAttempt;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.entity.MessageEvent;

/** Maps messages to API responses. Rendered bodies and links are never mapped. */
public final class MessageMapper {
    private MessageMapper() {}

    public static MessageResponse toResponse(Message message) {
        return new MessageResponse(
                message.getId(),
                message.getStatus(),
                message.getErrorCode(),
                message.getContactId(),
                message.getRecipient(),
                message.getTemplateKey(),
                message.getTemplateId(),
                message.getTemplateRevisionId(),
                message.getCategory(),
                message.getSubject(),
                message.getOrigin(),
                message.getOriginRef(),
                message.getCampaignId(),
                message.getProviderId(),
                message.getIdempotencyKey(),
                message.getExpiresAt(),
                message.getAttempts(),
                message.getNextAttemptAt(),
                message.getProviderMessageId(),
                message.getSentAt(),
                message.getFirstOpenedAt(),
                message.getFirstClickedAt(),
                message.getOpenTracking(),
                message.getClickTracking(),
                message.getCreatedAt(),
                message.getUpdatedAt());
    }

    public static DeliveryAttemptResponse toResponse(DeliveryAttempt attempt) {
        return new DeliveryAttemptResponse(
                attempt.getAttemptNumber(),
                attempt.getOutcome(),
                attempt.getErrorCode(),
                attempt.getCreatedAt());
    }

    public static MessageEventResponse toResponse(MessageEvent event) {
        return new MessageEventResponse(
                event.getType(),
                event.isAutomated(),
                event.getUrl(),
                event.getOccurredAt(),
                event.getSource());
    }
}
