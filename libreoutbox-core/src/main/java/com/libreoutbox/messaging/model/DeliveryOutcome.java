// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import java.time.Duration;
import java.util.UUID;

/** What happened to one claimed message, recorded together with the rest of its batch. */
public sealed interface DeliveryOutcome {
    UUID messageId();

    /** The provider accepted the email. */
    record Sent(UUID messageId, String providerMessageId, MessageContent content)
            implements DeliveryOutcome {}

    /**
     * A temporary failure: try again after {@code delay}. {@code countAttempt} is false when the
     * provider only asked to slow down (rate limit), which does not use up attempts.
     */
    record Retry(UUID messageId, String errorCode, Duration delay, boolean countAttempt)
            implements DeliveryOutcome {}

    /**
     * The message ends without being sent ({@code SUPPRESSED}, {@code CANCELLED}) or failed ({@code
     * FAILED}); {@code attempt} is the attempt outcome when the provider was called, else {@code
     * null}.
     */
    record Stopped(UUID messageId, MessageStatus status, String errorCode, AttemptOutcome attempt)
            implements DeliveryOutcome {}

    /** Nothing to send any more (the message is gone or final); drop its queue entry. */
    record Dropped(UUID messageId) implements DeliveryOutcome {}

    /** Not processed (the node is shutting down): return the entry without counting an attempt. */
    record Released(UUID messageId) implements DeliveryOutcome {}
}
