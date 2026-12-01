// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

/** Lifecycle of a sequence. */
public enum SequenceStatus {
    /** Never published; nothing runs. */
    DRAFT,
    /** Published: triggers enrol contacts. */
    ACTIVE,
    /** Published but no new contacts are enrolled; existing runs continue. */
    PAUSED,
    /** Deleted by a user: its runs were cancelled and it can no longer change. */
    ARCHIVED
}
