// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.MessageContent;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.TrackingMode;
import com.libreoutbox.templates.model.TemplateCategory;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;

/** Builders of messaging entities and snapshots for unit tests. */
final class MessagingFixtures {
    static final UUID WORKSPACE = UUID.fromString("0190a000-0000-7000-8000-000000000001");
    static final UUID CONTACT = UUID.fromString("0190a000-0000-7000-8000-000000000002");
    static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    private MessagingFixtures() {}

    static Message queuedMessage(TemplateCategory category) {
        return queuedMessage(category, MessageOrigin.API);
    }

    static Message queuedMessage(TemplateCategory category, MessageOrigin origin) {
        Message message =
                new Message(WORKSPACE, CONTACT, "ada@example.com", origin, null, null, null, 0);
        ReflectionTestUtils.setField(message, "id", UUID.randomUUID());
        message.useTemplate(UUID.randomUUID(), UUID.randomUUID(), "welcome", category);
        message.identify(null, "hash");
        message.queue(Map.of("data", Map.of("orderId", "A-1"), "variables", Map.of()), NOW);
        message.useContent(
                new MessageContent(
                        "Subject",
                        List.of("https://example.com/a"),
                        "tracking-hash",
                        "unsubscribe-hash"));

        return message;
    }

    /** A sent message whose opens and clicks are tracked the given way. */
    static Message trackedMessage(TrackingMode opens, TrackingMode clicks) {
        Message message = queuedMessage(TemplateCategory.TRANSACTIONAL, MessageOrigin.API);
        message.useTracking(opens, clicks);

        return message;
    }

    static ContactSnapshot contact(boolean subscribed, ContactStatus status) {
        return new ContactSnapshot(
                CONTACT,
                WORKSPACE,
                "ada@example.com",
                null,
                subscribed,
                status,
                Map.of("firstName", "Ada"),
                NOW,
                NOW);
    }
}
