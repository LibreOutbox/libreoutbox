// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.ActivityItem;
import com.libreoutbox.messaging.repository.MessageRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Messages of a contact for its timeline, at the time they were accepted (read with
 * ix_messages_contact).
 */
@Component
@RequiredArgsConstructor
public class MessageActivitySource implements ContactActivitySource {
    public static final String TYPE = "message";

    private static final String CREATED_AT = "createdAt";

    private final MessageRepository messages;

    @Override
    @Transactional(readOnly = true)
    public List<ActivityItem> recent(
            UUID workspaceId, UUID contactId, @Nullable KeysetCursor before, int limit) {
        Specification<Message> filter =
                ListFilters.inWorkspace(
                        workspaceId,
                        ListFilters.equalTo("contactId", contactId),
                        before == null ? null : before.<Message>after(CREATED_AT));

        return messages
                .findBy(
                        filter,
                        query ->
                                query.sortBy(KeysetCursor.newestFirst(CREATED_AT))
                                        .limit(limit)
                                        .all())
                .stream()
                .map(MessageActivitySource::toItem)
                .toList();
    }

    private static ActivityItem toItem(Message message) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("messageId", message.getId());
        details.put("status", message.getStatus().name());
        details.put("subject", message.getSubject());
        details.put("template", message.getTemplateKey());
        details.put("origin", message.getOrigin().name());

        if (message.getCampaignId() != null) {
            details.put("campaignId", message.getCampaignId());
        }

        return new ActivityItem(
                TYPE,
                message.getId(),
                message.getCreatedAt(),
                message.getTemplateKey(),
                details,
                new ActivityItem.MessageLink(
                        message.getId(), message.getTemplateKey(), message.getSubject()));
    }
}
