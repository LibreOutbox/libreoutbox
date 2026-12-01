// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.scheduling.PeriodicJob;
import com.libreoutbox.messaging.config.MessagingProperties;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Clears expired message content every {@code libreoutbox.messaging.retention-interval}. */
@Slf4j
@Component
public class MessageRetentionJob implements PeriodicJob {
    private final MessageRetention retention;
    private final Duration interval;

    public MessageRetentionJob(MessageRetention retention, MessagingProperties properties) {
        this.retention = retention;
        this.interval = properties.retentionInterval();
    }

    @Override
    public String name() {
        return "messaging.content-retention";
    }

    @Override
    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        int cleared = retention.clearExpiredContent();
        log.debug("Cleared the content of {} messages", cleared);
    }
}
