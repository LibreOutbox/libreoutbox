// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import java.time.Instant;
import java.util.UUID;

/**
 * A lifecycle or engagement event of a message was stored. Published inside the recording
 * transaction, so listeners can join it ({@code @EventListener}) or react after commit
 * ({@code @TransactionalEventListener}). Sequences use it to continue after a send ({@code SENT},
 * {@code FAILED}, {@code SUPPRESSED}); campaigns use it to update recipient states.
 *
 * @param contactId the contact, or {@code null} after erasure
 * @param campaignId the campaign, or {@code null}
 * @param originRef the origin reference (for example a sequence run id), or {@code null}
 */
public record MessageEventRecorded(
        UUID workspaceId,
        UUID messageId,
        UUID contactId,
        UUID campaignId,
        MessageOrigin origin,
        String originRef,
        MessageEventType type,
        Instant occurredAt) {}
