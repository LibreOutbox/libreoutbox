// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.model;

/** Why an address must not receive email. */
public enum SuppressionReason {
    /** The receiving server permanently rejected the address. */
    HARD_BOUNCE,
    /** The address bounced temporarily too many times in a row. */
    SOFT_BOUNCE,
    /** The recipient reported an email as spam. */
    COMPLAINT,
    /** Suppressed by a person or an API client. */
    MANUAL;

    /**
     * Severity used when an address is suppressed again: a complaint is never replaced by a bounce
     * and a bounce never by a manual suppression, so the strongest signal is kept.
     */
    public int severity() {
        return switch (this) {
            case COMPLAINT -> 3;
            case HARD_BOUNCE -> 2;
            case SOFT_BOUNCE -> 1;
            case MANUAL -> 0;
        };
    }
}
