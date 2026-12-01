// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.entity.MessageEvent;
import com.libreoutbox.messaging.model.ActivityItem;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.repository.MessageEventRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Message events of a contact for its timeline (read with ix_message_events_contact), each linked
 * to its message with the template key and subject (one more query per page). {@code QUEUED} and
 * {@code SUPPRESSED} are left out because the message entry itself shows the acceptance and its
 * status.
 */
@Component
@RequiredArgsConstructor
public class MessageEventActivitySource implements ContactActivitySource {
    public static final String TYPE = "message_event";

    private static final String OCCURRED_AT = "occurredAt";

    private static final Set<MessageEventType> EXCLUDED =
            Set.of(MessageEventType.QUEUED, MessageEventType.SUPPRESSED);

    private final MessageEventRepository events;
    private final MessageRepository messages;

    @Override
    @Transactional(readOnly = true)
    public List<ActivityItem> recent(
            UUID workspaceId, UUID contactId, @Nullable KeysetCursor before, int limit) {
        Specification<MessageEvent> filter =
                ListFilters.inWorkspace(
                        workspaceId,
                        ListFilters.equalTo("contactId", contactId),
                        (root, query, cb) -> cb.not(root.get("type").in(EXCLUDED)),
                        before == null ? null : before.<MessageEvent>after(OCCURRED_AT));
        List<MessageEvent> found =
                events.findBy(
                        filter,
                        query ->
                                query.sortBy(KeysetCursor.newestFirst(OCCURRED_AT))
                                        .limit(limit)
                                        .all());
        Map<UUID, Message> byId =
                messages
                        .findByWorkspaceIdAndIdIn(
                                workspaceId,
                                found.stream()
                                        .map(MessageEvent::getMessageId)
                                        .collect(Collectors.toSet()))
                        .stream()
                        .collect(Collectors.toMap(Message::getId, Function.identity()));

        return found.stream().map(event -> toItem(event, byId.get(event.getMessageId()))).toList();
    }

    private static ActivityItem toItem(MessageEvent event, @Nullable Message message) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("messageId", event.getMessageId());
        details.put("automated", event.isAutomated());

        if (event.getUrl() != null) {
            details.put("url", event.getUrl());
        }

        ActivityItem.MessageLink link =
                message == null
                        ? null
                        : new ActivityItem.MessageLink(
                                message.getId(), message.getTemplateKey(), message.getSubject());

        return new ActivityItem(
                TYPE, event.getId(), event.getOccurredAt(), event.getType().name(), details, link);
    }
}
