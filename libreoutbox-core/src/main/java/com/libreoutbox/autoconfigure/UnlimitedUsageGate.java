// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.spi.usage.UsageGate;
import com.libreoutbox.spi.usage.UsageMeter;

/** Open-source default: no allowances. */
class UnlimitedUsageGate implements UsageGate {
    @Override
    public void consume(String billingRef, UsageMeter meter, long amount, String idempotencyKey) {
        // Self-hosted installations are not metered.
    }

    @Override
    public boolean allows(String billingRef, UsageMeter meter, long amount) {
        return true;
    }
}
