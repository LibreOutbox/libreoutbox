// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.scheduling.PeriodicJob;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Deletes sessions that expired more than a day ago, hourly. */
@Component
@RequiredArgsConstructor
public class SessionCleanupJob implements PeriodicJob {
    private final SessionService sessions;

    @Override
    public String name() {
        return "identity.session-cleanup";
    }

    @Override
    public Duration interval() {
        return Duration.ofHours(1);
    }

    @Override
    public void run() {
        sessions.deleteExpired();
    }
}
