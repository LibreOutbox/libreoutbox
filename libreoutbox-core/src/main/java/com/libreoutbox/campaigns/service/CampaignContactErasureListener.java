// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import com.libreoutbox.campaigns.model.RecipientSkipReason;
import com.libreoutbox.campaigns.model.RecipientStatus;
import com.libreoutbox.campaigns.repository.CampaignRecipientRepository;
import com.libreoutbox.contacts.model.ContactDeletedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Erases a deleted contact from campaign recipients in the deleting transaction: pending recipients
 * are skipped and the contact reference is cleared, so reports keep anonymous counts.
 */
@Component
@RequiredArgsConstructor
public class CampaignContactErasureListener {
    private final CampaignRecipientRepository recipients;

    @EventListener
    public void onContactDeleted(ContactDeletedEvent event) {
        recipients.skipPendingForContact(
                event.workspaceId(),
                event.contactId(),
                RecipientSkipReason.CONTACT_ERASED,
                RecipientStatus.PENDING,
                RecipientStatus.SKIPPED);
        recipients.eraseContact(event.workspaceId(), event.contactId());
    }
}
