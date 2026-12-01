// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/** Lifecycle and engagement events of a message. */
public enum MessageEventType {
    QUEUED,
    SENT,
    FAILED,
    SUPPRESSED,
    CANCELLED,
    OPENED,
    CLICKED,
    BOUNCED,
    UNSUBSCRIBED,
    /** The provider reported delivery to the receiving server (provider feedback). */
    DELIVERED,
    /** The recipient reported the email as spam (provider feedback). */
    COMPLAINED,
    /** The provider reported a temporary delivery delay (provider feedback). */
    DEFERRED
}
