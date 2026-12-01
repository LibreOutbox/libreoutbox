// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.events.api.dto.EventResponse;
import com.libreoutbox.events.service.EventService;
import com.libreoutbox.messaging.model.ActivityItem;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Recorded events of a contact for its timeline. LibreOutbox's own {@code email.*} events are left
 * out because the message and message event entries show the same facts. Event data is not included
 * (it can be large); {@code GET /v1/events} returns it.
 */
@Component
@RequiredArgsConstructor
public class EventActivitySource implements ContactActivitySource {
    public static final String TYPE = "event";

    private final EventService events;

    @Override
    public List<ActivityItem> recent(
            UUID workspaceId, UUID contactId, @Nullable KeysetCursor before, int limit) {
        return events.recentForContact(workspaceId, contactId, false, before, limit).stream()
                .map(EventActivitySource::toItem)
                .toList();
    }

    private static ActivityItem toItem(EventResponse event) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("eventId", event.eventId());

        if (event.correlationKey() != null) {
            details.put("correlationKey", event.correlationKey());
        }

        return new ActivityItem(TYPE, event.id(), event.occurredAt(), event.name(), details);
    }
}
