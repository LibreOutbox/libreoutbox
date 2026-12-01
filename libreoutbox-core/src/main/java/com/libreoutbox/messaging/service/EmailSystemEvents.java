// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.events.service.EventService;
import com.libreoutbox.messaging.entity.Message;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Records the reserved {@code email.*} events of a contact (so sequences can be triggered by them)
 * in the caller's transaction. Messages of erased contacts record nothing. The event data holds
 * identifiers only, never addresses or content.
 */
@Component
@RequiredArgsConstructor
public class EmailSystemEvents {
    public static final String SENT = "email.sent";
    public static final String FAILED = "email.failed";
    public static final String BOUNCED = "email.bounced";
    public static final String OPENED = "email.opened";
    public static final String CLICKED = "email.clicked";
    public static final String UNSUBSCRIBED = "email.unsubscribed";
    public static final String DELIVERED = "email.delivered";
    public static final String COMPLAINED = "email.complained";

    private final EventService events;

    public void record(String name, Message message) {
        record(name, message, Map.of());
    }

    public void record(String name, Message message, Map<String, Object> extra) {
        if (message.getContactId() == null) {
            return;
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("messageId", message.getId().toString());
        data.put("template", message.getTemplateKey());

        if (message.getCampaignId() != null) {
            data.put("campaignId", message.getCampaignId().toString());
        }

        data.putAll(extra);
        events.recordSystemEvent(message.getWorkspaceId(), name, message.getContactId(), data);
    }
}
