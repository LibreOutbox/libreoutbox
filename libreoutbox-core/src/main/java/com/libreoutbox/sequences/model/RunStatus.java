// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

import java.util.Set;

/** Lifecycle of a sequence run. */
public enum RunStatus {
    /** Executing or due to execute its current step at {@code wakeAt}. */
    ACTIVE,
    /** Waiting for an event until its timeout. */
    WAITING,
    /** Reached a step without a following branch. */
    COMPLETED,
    /** Reached an {@code EXIT} step. */
    EXITED,
    /** A step failed without a {@code failed} branch, or the step limit was reached. */
    FAILED,
    /** Exceeded the sequence's {@code maxLifetime}. */
    EXPIRED,
    /** Cancelled by a user, by archiving the sequence or by erasing the contact. */
    CANCELLED;

    /** Runs that have not ended yet. */
    public static final Set<RunStatus> OPEN = Set.of(ACTIVE, WAITING);

    public boolean isOpen() {
        return OPEN.contains(this);
    }
}
