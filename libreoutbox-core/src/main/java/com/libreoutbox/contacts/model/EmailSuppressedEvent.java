// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.model;

import java.util.UUID;

/**
 * An address was suppressed (or its suppression reason changed). Published inside the transaction;
 * the contacts feature updates the matching contact's status from it.
 */
public record EmailSuppressedEvent(UUID workspaceId, String email, SuppressionReason reason) {
    @Override
    public String toString() {
        return "EmailSuppressedEvent[workspaceId=" + workspaceId + ", reason=" + reason + "]";
    }
}
