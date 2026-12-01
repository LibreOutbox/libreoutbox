// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.TestProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class SequenceScheduleJobTest {
    private final SequenceScheduler scheduler = mock(SequenceScheduler.class);
    private final SequenceScheduleJob job =
            new SequenceScheduleJob(scheduler, TestProperties.defaults());

    @Test
    void given_twoDueSchedules_when_run_then_firesUntilNothingIsDue() {
        // GIVEN
        when(scheduler.fireNext()).thenReturn(true, true, false);

        // WHEN
        job.run();

        // THEN
        verify(scheduler, times(3)).fireNext();
        assertThat(job.name()).isEqualTo("sequences.schedules");
        assertThat(job.interval()).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void given_endlessDueSchedules_when_fireDue_then_stopsAtTheBatchLimit() {
        // GIVEN
        when(scheduler.fireNext()).thenReturn(true);

        // WHEN
        int fired = job.fireDue();

        // THEN
        assertThat(fired).isEqualTo(SequenceScheduleJob.MAX_BATCHES);
    }
}
