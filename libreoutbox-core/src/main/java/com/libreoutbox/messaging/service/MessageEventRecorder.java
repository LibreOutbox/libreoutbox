// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.entity.MessageEvent;
import com.libreoutbox.messaging.model.EventSource;
import com.libreoutbox.messaging.model.MessageEventRecorded;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.repository.MessageEventRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Stores message events and announces each with a {@link MessageEventRecorded}. */
@Component
@RequiredArgsConstructor
public class MessageEventRecorder {
    private final MessageEventRepository events;
    private final ApplicationEventPublisher publisher;

    /** Records an event LibreOutbox observed itself. */
    public void record(Message message, MessageEventType type, Instant occurredAt) {
        record(message, type, occurredAt, EventSource.LIBREOUTBOX);
    }

    public void record(
            Message message, MessageEventType type, Instant occurredAt, EventSource source) {
        record(message, type, false, null, occurredAt, source);
    }

    public void record(
            Message message,
            MessageEventType type,
            boolean automated,
            String url,
            Instant occurredAt,
            EventSource source) {
        events.save(new MessageEvent(message, type, automated, url, occurredAt, source));
        publisher.publishEvent(
                new MessageEventRecorded(
                        message.getWorkspaceId(),
                        message.getId(),
                        message.getContactId(),
                        message.getCampaignId(),
                        message.getOrigin(),
                        message.getOriginRef(),
                        type,
                        occurredAt));
    }
}
