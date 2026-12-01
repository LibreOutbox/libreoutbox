// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

/** How LibreOutbox reacts to a failed submission. */
public enum FailureKind {
    /** May succeed later (timeouts, 4xx SMTP replies, rate limits, provider outages): retried. */
    TEMPORARY,
    /** Will not succeed by retrying (rejected credentials, invalid content): not retried. */
    PERMANENT,
    /** The provider permanently rejected the recipient address: a hard bounce. */
    RECIPIENT_REJECTED
}
