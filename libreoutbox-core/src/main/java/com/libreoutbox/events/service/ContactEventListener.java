// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.service;

import com.libreoutbox.contacts.model.ContactCreatedEvent;
import com.libreoutbox.contacts.model.ContactDeletedEvent;
import com.libreoutbox.contacts.model.ContactUnsubscribedEvent;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Turns contact lifecycle changes into the reserved {@code contact.created} and {@code
 * contact.unsubscribed} events (so sequences can be triggered by them) and erases the events of
 * deleted contacts. Runs inside the contact's transaction, so both commit or roll back together.
 */
@Component
@RequiredArgsConstructor
public class ContactEventListener {
    public static final String CONTACT_CREATED = "contact.created";
    public static final String CONTACT_UNSUBSCRIBED = "contact.unsubscribed";

    private final EventService events;

    @EventListener
    public void onCreated(ContactCreatedEvent event) {
        events.recordSystemEvent(event.workspaceId(), CONTACT_CREATED, event.contactId(), Map.of());
    }

    @EventListener
    public void onUnsubscribed(ContactUnsubscribedEvent event) {
        events.recordSystemEvent(
                event.workspaceId(),
                CONTACT_UNSUBSCRIBED,
                event.contactId(),
                Map.of("source", event.source().name()));
    }

    @EventListener
    public void onDeleted(ContactDeletedEvent event) {
        events.deleteForContact(event.workspaceId(), event.contactId());
    }
}
