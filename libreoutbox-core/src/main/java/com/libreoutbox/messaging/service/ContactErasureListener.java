// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.contacts.model.ContactDeletedEvent;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.repository.DeliveryQueueRepository;
import com.libreoutbox.messaging.repository.MessageEventRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Erases a deleted contact from its messages in the deleting transaction: queued messages are
 * cancelled, the address, subject and content are removed and the contact reference is cleared.
 * Anonymous statuses, attempts and events stay for statistics.
 */
@Component
@RequiredArgsConstructor
public class ContactErasureListener {
    private final MessageRepository messages;
    private final MessageEventRepository events;
    private final DeliveryQueueRepository queue;

    @EventListener
    public void onContactDeleted(ContactDeletedEvent event) {
        queue.deleteUnclaimedForContact(event.workspaceId(), event.contactId());
        messages.cancelQueuedForContact(
                event.workspaceId(),
                event.contactId(),
                DeliveryPreparation.CONTACT_ERASED,
                MessageStatus.QUEUED,
                MessageStatus.CANCELLED);
        messages.eraseContact(event.workspaceId(), event.contactId());
        events.eraseContact(event.workspaceId(), event.contactId());
    }
}
