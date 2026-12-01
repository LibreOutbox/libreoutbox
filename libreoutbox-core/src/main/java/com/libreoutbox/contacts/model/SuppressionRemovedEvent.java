// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.model;

import java.util.UUID;

/**
 * The suppression of an address was removed. Published inside the transaction; the contacts feature
 * reactivates the matching contact from it.
 */
public record SuppressionRemovedEvent(UUID workspaceId, String email) {
    @Override
    public String toString() {
        return "SuppressionRemovedEvent[workspaceId=" + workspaceId + "]";
    }
}
