// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.model;

/** Dispatch state of a captured recipient; the message itself has its own delivery status. */
public enum RecipientStatus {
    /** Waiting to be dispatched. */
    PENDING,
    /** A message was queued for the recipient. */
    QUEUED,
    /** Not sent; see the skip reason. */
    SKIPPED,
    /** The campaign was cancelled before the recipient was dispatched. */
    CANCELLED
}
