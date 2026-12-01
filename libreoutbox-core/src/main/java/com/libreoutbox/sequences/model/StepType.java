// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

/** The kinds of sequence steps. */
public enum StepType {
    SEND_EMAIL,
    DELAY,
    WAIT_FOR_EVENT,
    CONDITION,
    WEBHOOK,
    UPDATE_CONTACT,
    EXIT;

    /** Steps that pause a run, so a cycle through one of them cannot loop instantly. */
    public boolean pauses() {
        return this == DELAY || this == WAIT_FOR_EVENT;
    }
}
