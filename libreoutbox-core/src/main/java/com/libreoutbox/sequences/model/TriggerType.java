// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

/** What starts runs of a sequence. */
public enum TriggerType {
    /** A recorded event with the trigger's event name. */
    EVENT,
    /** {@code POST /v1/sequences/{id}/runs}. */
    MANUAL,
    /** A cron schedule enrolling the eligible contacts of an audience (or of the workspace). */
    SCHEDULE
}
