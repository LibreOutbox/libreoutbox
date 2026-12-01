// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

/** Severity of a bounce. */
public enum BounceType {
    /** Permanent (unknown mailbox, invalid domain): the address is suppressed at once. */
    HARD,
    /** Temporary (mailbox full, greylisting): suppressed only after repeated soft bounces. */
    SOFT
}
