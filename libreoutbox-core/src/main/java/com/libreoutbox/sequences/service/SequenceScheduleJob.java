// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.scheduling.PeriodicJob;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * Fires due sequence schedules (scheduled triggers) every {@code
 * libreoutbox.sequences.schedule-interval}. Each run fires at most {@link #MAX_BATCHES} schedule
 * batches so one large audience cannot hold the job; the rest is fired by the next run.
 */
@Component
public class SequenceScheduleJob implements PeriodicJob {
    static final int MAX_BATCHES = 50;

    private final SequenceScheduler scheduler;
    private final Duration interval;

    public SequenceScheduleJob(SequenceScheduler scheduler, LibreOutboxProperties properties) {
        this.scheduler = scheduler;
        this.interval = properties.sequences().scheduleInterval();
    }

    @Override
    public String name() {
        return "sequences.schedules";
    }

    @Override
    public Duration interval() {
        return interval;
    }

    @Override
    public void run() {
        fireDue();
    }

    /** Fires due schedules; returns how many schedule batches were fired. */
    public int fireDue() {
        int fired = 0;

        while (fired < MAX_BATCHES && scheduler.fireNext()) {
            fired++;
        }

        return fired;
    }
}
