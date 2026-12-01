// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import java.util.List;
import java.util.UUID;

/**
 * Entries of one delivery lane (one provider, so one workspace) claimed together under one claim
 * token.
 */
public record LaneBatch(
        UUID workspaceId, UUID providerId, UUID claimToken, List<ClaimedEntry> entries) {
    public LaneBatch {
        entries = List.copyOf(entries);
    }

    /**
     * One claimed message.
     *
     * @param attempts the attempt number of this claim (1-based)
     * @param interrupted whether a previous claim's lease expired before it recorded an outcome
     */
    public record ClaimedEntry(UUID messageId, int attempts, boolean interrupted) {}
}
