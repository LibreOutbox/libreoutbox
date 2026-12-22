// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.events.api.dto.EventResponse;
import com.libreoutbox.events.service.ContactEventListener;
import com.libreoutbox.events.service.EventService;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.ActivityItem;
import com.libreoutbox.messaging.repository.MessageRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Recorded events of a contact for its timeline. LibreOutbox's own {@code email.*} events are left
 * out because the message and message event entries show the same facts. Event data is not included
 * (it can be large); {@code GET /v1/events} returns it. An unsubscribe links to the message that
 * prompted it, when known (one more query per page that has one).
 */
@Component
@RequiredArgsConstructor
public class EventActivitySource implements ContactActivitySource {
    public static final String TYPE = "event";

    private final EventService events;
    private final MessageRepository messages;

    @Override
    public List<ActivityItem> recent(
            UUID workspaceId, UUID contactId, @Nullable KeysetCursor before, int limit) {
        List<EventResponse> found =
                events.recentForContact(workspaceId, contactId, false, before, limit);
        Map<UUID, Message> prompting = promptingMessages(workspaceId, contactId, found);

        return found.stream()
                .map(event -> toItem(event, messageIdOf(event).map(prompting::get).orElse(null)))
                .toList();
    }

    private Map<UUID, Message> promptingMessages(
            UUID workspaceId, UUID contactId, List<EventResponse> found) {
        Set<UUID> ids =
                found.stream()
                        .flatMap(event -> messageIdOf(event).stream())
                        .collect(Collectors.toSet());

        if (ids.isEmpty()) {
            return Map.of();
        }

        return messages.findByWorkspaceIdAndIdIn(workspaceId, ids).stream()
                .filter(message -> contactId.equals(message.getContactId()))
                .collect(Collectors.toMap(Message::getId, Function.identity()));
    }

    /** Only LibreOutbox writes this reserved event; other events' data belongs to the client. */
    private static Optional<UUID> messageIdOf(EventResponse event) {
        if (!ContactEventListener.CONTACT_UNSUBSCRIBED.equals(event.name())) {
            return Optional.empty();
        }

        return Optional.ofNullable(event.data().get(ContactEventListener.MESSAGE_ID))
                .map(value -> UUID.fromString(value.toString()));
    }

    private static ActivityItem toItem(EventResponse event, @Nullable Message message) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("eventId", event.eventId());

        if (event.correlationKey() != null) {
            details.put("correlationKey", event.correlationKey());
        }

        ActivityItem.MessageLink link =
                message == null
                        ? null
                        : new ActivityItem.MessageLink(
                                message.getId(), message.getTemplateKey(), message.getSubject());

        return new ActivityItem(TYPE, event.id(), event.occurredAt(), event.name(), details, link);
    }
}
