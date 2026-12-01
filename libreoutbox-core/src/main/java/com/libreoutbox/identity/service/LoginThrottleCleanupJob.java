// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.scheduling.PeriodicJob;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Deletes sign-in throttles outside the failure window, hourly. */
@Component
@RequiredArgsConstructor
public class LoginThrottleCleanupJob implements PeriodicJob {
    private final LoginThrottleService throttles;

    @Override
    public String name() {
        return "identity.login-throttle-cleanup";
    }

    @Override
    public Duration interval() {
        return Duration.ofHours(1);
    }

    @Override
    public void run() {
        throttles.deleteStale();
    }
}
