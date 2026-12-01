// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

/** Whether a contact may enter a sequence again. */
public enum Reentry {
    /** At most one run per contact, ever. */
    ONCE,
    /** A new run only when the contact has no active or waiting run. */
    AFTER_COMPLETION,
    /** Any number of simultaneous runs. */
    CONCURRENT
}
