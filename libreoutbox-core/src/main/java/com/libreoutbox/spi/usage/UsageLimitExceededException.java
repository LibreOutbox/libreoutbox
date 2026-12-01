// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.usage;

/** Thrown by a {@link UsageGate} when an allowance is exhausted. The message is shown to users. */
public class UsageLimitExceededException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public UsageLimitExceededException(String message) {
        super(message);
    }
}
