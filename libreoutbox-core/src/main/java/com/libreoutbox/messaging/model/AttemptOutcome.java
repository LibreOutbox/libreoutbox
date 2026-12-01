// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/** Result of one submission attempt to the provider. */
public enum AttemptOutcome {
    SENT,
    /** A temporary failure; the message is queued again with a backoff. */
    RETRY,
    FAILED,
    /** The provider permanently rejected the recipient (hard bounce). */
    BOUNCED,
    /** The worker's lease expired before it recorded an outcome (for example, a crash). */
    INTERRUPTED
}
