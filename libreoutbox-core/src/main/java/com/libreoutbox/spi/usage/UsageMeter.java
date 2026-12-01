// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.usage;

/** Metered quantities that a {@link UsageGate} can limit. */
public enum UsageMeter {
    /** One per accepted outbound email (transactional, sequence or campaign). */
    EMAILS,
    /** Contacts stored in a workspace. */
    CONTACTS
}
