// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/** The outcome of one command of {@code MessageService.enqueueBatch}. */
public sealed interface EnqueueOutcome {
    /** The message was stored (queued, suppressed, or the existing one for a repeated key). */
    record Accepted(EnqueueResult result) implements EnqueueOutcome {}

    /** The message could not be accepted; nothing was stored for it. */
    record Rejected(MessageRejectedException rejection) implements EnqueueOutcome {}
}
