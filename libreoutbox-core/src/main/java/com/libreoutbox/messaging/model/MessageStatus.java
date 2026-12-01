// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/**
 * Lifecycle of an outbound message. Only {@code QUEUED} is in flight, also while a worker submits
 * it (claims are held in the delivery queue, not on the message row); the others are final. A hard
 * bounce ends as {@code FAILED} with the provider's error code and a {@code BOUNCED} event.
 */
public enum MessageStatus {
    /** Waiting for the delivery worker (also between retries). */
    QUEUED,
    /** Submitted to the provider (not necessarily delivered to the inbox). */
    SENT,
    /** Permanently failed, or retries exhausted. */
    FAILED,
    /** Not sent because the address is suppressed or the contact did not consent. */
    SUPPRESSED,
    /** Cancelled before it was sent. */
    CANCELLED;

    public boolean isFinal() {
        return this != QUEUED;
    }
}
