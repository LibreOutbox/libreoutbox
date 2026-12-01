// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.policy;

import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.model.SuppressionReason;

/**
 * Derives a contact's status from the suppression of its address and whether the contact opted out
 * of marketing email: a complaint wins over a bounce, a bounce wins over an opt-out. A contact that
 * never subscribed stays {@code ACTIVE}: it receives transactional email, and its missing consent
 * alone keeps marketing email away. Manual suppressions block sending without changing the status.
 */
public final class ContactStatusPolicy {
    private ContactStatusPolicy() {}

    public static ContactStatus statusFor(boolean optedOut, SuppressionReason suppression) {
        if (suppression == SuppressionReason.COMPLAINT) {
            return ContactStatus.COMPLAINED;
        }

        if (suppression == SuppressionReason.HARD_BOUNCE
                || suppression == SuppressionReason.SOFT_BOUNCE) {
            return ContactStatus.BOUNCED;
        }

        return optedOut ? ContactStatus.UNSUBSCRIBED : ContactStatus.ACTIVE;
    }

    /** A spam complaint also withdraws the contact's marketing consent. */
    public static boolean withdrawsConsent(SuppressionReason suppression) {
        return suppression == SuppressionReason.COMPLAINT;
    }
}
