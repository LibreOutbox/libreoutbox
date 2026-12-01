// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.policy;

import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.templates.model.TemplateCategory;
import java.util.Optional;

/**
 * Decides whether a message may be sent. A suppressed address (bounce, complaint, manual) blocks
 * every category; missing marketing consent blocks only marketing email, so transactional email
 * (receipts, password resets) still reaches unsubscribed contacts. Checked when a message is
 * accepted and again right before it is sent, because consent can change in between.
 */
public final class SendConsentPolicy {
    /** The address is suppressed or the contact bounced or complained. */
    public static final String SUPPRESSED_ADDRESS = "SUPPRESSED_ADDRESS";

    /** A marketing message to a contact who unsubscribed. */
    public static final String UNSUBSCRIBED = "UNSUBSCRIBED";

    private SendConsentPolicy() {}

    /** The reason the message must not be sent, or empty when it may be sent. */
    public static Optional<String> blockingReason(
            TemplateCategory category, ContactSnapshot contact, boolean addressSuppressed) {
        if (addressSuppressed
                || contact.status() == ContactStatus.BOUNCED
                || contact.status() == ContactStatus.COMPLAINED) {
            return Optional.of(SUPPRESSED_ADDRESS);
        }

        if (category == TemplateCategory.MARKETING && !contact.subscribed()) {
            return Optional.of(UNSUBSCRIBED);
        }

        return Optional.empty();
    }
}
