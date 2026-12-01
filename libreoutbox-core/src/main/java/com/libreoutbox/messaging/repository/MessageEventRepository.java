// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.repository;

import com.libreoutbox.messaging.entity.MessageEvent;
import com.libreoutbox.messaging.model.MessageEventType;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Message events. Every lookup is scoped to a workspace or to one message. */
public interface MessageEventRepository
        extends JpaRepository<MessageEvent, UUID>, JpaSpecificationExecutor<MessageEvent> {
    List<MessageEvent> findByWorkspaceIdAndMessageIdOrderByOccurredAtAsc(
            UUID workspaceId, UUID messageId);

    boolean existsByMessageIdAndType(UUID messageId, MessageEventType type);

    boolean existsByMessageIdAndTypeAndAutomated(
            UUID messageId, MessageEventType type, boolean automated);

    boolean existsByMessageIdAndTypeAndUrl(UUID messageId, MessageEventType type, String url);

    /** The message id and type of an event. */
    interface MessageEventTypeRow {
        UUID getMessageId();

        MessageEventType getType();
    }

    /**
     * The given types of events of a page of messages (at most a page size of ids), read with
     * ix_message_events_message in one query.
     */
    @Query(
            "select distinct e.messageId as messageId, e.type as type from MessageEvent e"
                    + " where e.workspaceId = :workspaceId and e.messageId in :messageIds"
                    + " and e.type in :types")
    List<MessageEventTypeRow> findTypes(
            UUID workspaceId, Collection<UUID> messageIds, Collection<MessageEventType> types);

    /** Removes the contact reference of an erased contact's events (GDPR erasure). */
    @Modifying
    @Query(
            "update MessageEvent e set e.contactId = null, e.version = e.version + 1"
                    + " where e.workspaceId = :workspaceId and e.contactId = :contactId")
    int eraseContact(UUID workspaceId, UUID contactId);
}
