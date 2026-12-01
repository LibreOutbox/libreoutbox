// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

/** What happened when a run executed a step; recorded in the run's step history. */
public enum StepOutcome {
    /** SEND_EMAIL: the message was queued. */
    SENT,
    /** SEND_EMAIL: the address is suppressed or the contact has no consent. */
    SUPPRESSED,
    /** SEND_EMAIL, WEBHOOK or UPDATE_CONTACT failed. */
    FAILED,
    /** DELAY started. */
    DELAYED,
    /** DELAY elapsed. */
    ELAPSED,
    /** WAIT_FOR_EVENT started waiting. */
    WAITING,
    /** WAIT_FOR_EVENT received its event. */
    RECEIVED,
    /** WAIT_FOR_EVENT timed out. */
    TIMED_OUT,
    /** CONDITION matched. */
    YES,
    /** CONDITION did not match. */
    NO,
    /** WEBHOOK delivered. */
    DELIVERED,
    /** WEBHOOK (or an unexpected error) failed temporarily and is retried later. */
    RETRYING,
    /** UPDATE_CONTACT applied its changes. */
    UPDATED,
    /** EXIT ended the run. */
    EXITED
}
