// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import com.libreoutbox.common.api.SearchTerm;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Filters of the message list; {@code null} filters match every message.
 *
 * @param term exact match on the message id, idempotency key, provider message id, origin reference
 *     or recipient address
 * @param status only messages in this status
 * @param contactId only messages of this contact
 * @param campaignId only messages of this campaign
 * @param templateKey only messages of this template
 * @param origin only messages from this origin
 * @param from only messages created at or after this instant
 * @param to only messages created before this instant
 */
public record MessageFilter(
        @Nullable SearchTerm term,
        @Nullable MessageStatus status,
        @Nullable UUID contactId,
        @Nullable UUID campaignId,
        @Nullable String templateKey,
        @Nullable MessageOrigin origin,
        @Nullable Instant from,
        @Nullable Instant to) {}
