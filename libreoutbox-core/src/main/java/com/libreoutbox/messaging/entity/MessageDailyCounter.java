// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Sending statistics of a workspace for one UTC day, updated by increments. */
@Getter
@Entity
@Table(name = "message_daily_counters")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MessageDailyCounter {
    @EmbeddedId private DailyCounterKey key;

    @Column(nullable = false)
    private long sent;

    @Column(nullable = false)
    private long delivered;

    @Column(nullable = false)
    private long opened;

    @Column(nullable = false)
    private long clicked;

    @Column(nullable = false)
    private long bounced;

    @Column(nullable = false)
    private long failed;

    @Column(nullable = false)
    private long complained;

    @Column(nullable = false)
    private long unsubscribed;

    public MessageDailyCounter(DailyCounterKey key) {
        this.key = key;
    }
}
