// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.usage;

/**
 * Applies plan allowances. The open-source default is unlimited; the hosted edition delegates to
 * its billing/metering service. Calls happen inside the transaction that accepts the work, so a
 * denied consumption rolls the work back.
 */
public interface UsageGate {
    /**
     * Consumes {@code amount} of a meter for the workspace's billing reference. Implementations
     * must be idempotent per {@code idempotencyKey} and throw {@link UsageLimitExceededException}
     * when the allowance is exhausted.
     */
    void consume(String billingRef, UsageMeter meter, long amount, String idempotencyKey);

    /** Whether {@code amount} more units would fit in the allowance (no consumption). */
    boolean allows(String billingRef, UsageMeter meter, long amount);
}
