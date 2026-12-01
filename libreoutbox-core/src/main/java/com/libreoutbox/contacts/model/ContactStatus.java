// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.model;

/**
 * Deliverability state of a contact. {@code BOUNCED} and {@code COMPLAINED} follow a suppression of
 * the contact's address and take precedence over {@code UNSUBSCRIBED}, which means the contact
 * opted out of marketing email. A contact that never subscribed is {@code ACTIVE}.
 */
public enum ContactStatus {
    ACTIVE,
    BOUNCED,
    COMPLAINED,
    UNSUBSCRIBED
}
