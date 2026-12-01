// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import java.util.Set;

/**
 * The furthest a message got, for lists that show one status per email: its sending status until
 * the provider accepted it, then the most telling delivery feedback or engagement (a complaint or
 * bounce outweighs a click, a click an open, an open a delivery report).
 */
public enum MessageDeliveryState {
    QUEUED,
    SENT,
    DEFERRED,
    DELIVERED,
    OPENED,
    CLICKED,
    BOUNCED,
    COMPLAINED,
    FAILED,
    SUPPRESSED,
    CANCELLED;

    /**
     * The state of a message with its status, whether it was opened or clicked, and the types of
     * delivery feedback events it received.
     */
    public static MessageDeliveryState of(
            MessageStatus status, boolean opened, boolean clicked, Set<MessageEventType> feedback) {
        return switch (status) {
            case QUEUED -> QUEUED;
            case FAILED -> FAILED;
            case SUPPRESSED -> SUPPRESSED;
            case CANCELLED -> CANCELLED;
            case SENT -> afterSending(opened, clicked, feedback);
        };
    }

    private static MessageDeliveryState afterSending(
            boolean opened, boolean clicked, Set<MessageEventType> feedback) {
        if (feedback.contains(MessageEventType.COMPLAINED)) {
            return COMPLAINED;
        }

        if (feedback.contains(MessageEventType.BOUNCED)) {
            return BOUNCED;
        }

        if (clicked) {
            return CLICKED;
        }

        if (opened) {
            return OPENED;
        }

        if (feedback.contains(MessageEventType.DELIVERED)) {
            return DELIVERED;
        }

        return feedback.contains(MessageEventType.DEFERRED) ? DEFERRED : SENT;
    }
}
