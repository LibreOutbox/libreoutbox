// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/**
 * Order in which the delivery worker claims due messages: transactional and sequence messages
 * before bulk campaign messages, so a large campaign never delays a password reset.
 */
public enum DeliveryPriority {
    STANDARD(0),
    BULK(10);

    private final int rank;

    DeliveryPriority(int rank) {
        this.rank = rank;
    }

    /** The stored value; lower ranks are claimed first. */
    public int rank() {
        return rank;
    }
}
