// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.messaging.model.ActivityItem;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Contributes entries to a contact's activity timeline ({@code GET /v1/contacts/{id}/activity}).
 * Messaging contributes messages, message events and recorded events; other features (such as
 * sequences with their runs) add a bean implementing this interface.
 */
public interface ContactActivitySource {
    /**
     * The contact's entries older than {@code before} (from the newest without it), newest first by
     * {@code (occurredAt, id)}, at most {@code limit}. Implementations must only read the
     * workspace's data, use an index on {@code (workspace_id, contact_id, time)} and never count.
     */
    List<ActivityItem> recent(
            UUID workspaceId, UUID contactId, @Nullable KeysetCursor before, int limit);
}
