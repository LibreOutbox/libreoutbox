// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.scheduling.PeriodicJob;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobExecutionContext;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.SimpleTrigger;
import org.quartz.Trigger;
import org.quartz.TriggerKey;
import org.quartz.impl.matchers.GroupMatcher;

class PeriodicJobsTest {
    private final AtomicInteger runs = new AtomicInteger();
    private final PeriodicJob job = job("test.job", Duration.ofMinutes(5), runs::incrementAndGet);
    private final PeriodicJobs jobs = new PeriodicJobs(List.of(job));
    private final Scheduler scheduler = mock(Scheduler.class);

    @Test
    void given_job_when_buildingQuartzDefinitions_then_durableRepeatingTriggerWithInterval() {
        // WHEN
        JobDetail detail = PeriodicJobRegistrar.jobDetail(job);
        Trigger trigger = PeriodicJobRegistrar.trigger(job);

        // THEN
        assertThat(detail.isDurable()).isTrue();
        assertThat(detail.getJobDataMap().getString(PeriodicJobExecution.JOB_NAME))
                .isEqualTo("test.job");
        assertThat(trigger).isInstanceOf(SimpleTrigger.class);
        assertThat(((SimpleTrigger) trigger).getRepeatInterval()).isEqualTo(300_000L);
        assertThat(((SimpleTrigger) trigger).getRepeatCount())
                .isEqualTo(SimpleTrigger.REPEAT_INDEFINITELY);
    }

    @Test
    void given_noExistingTrigger_when_registering_then_jobIsScheduled() throws Exception {
        // GIVEN
        PeriodicJobRegistrar registrar = new PeriodicJobRegistrar(scheduler, jobs);

        // WHEN
        registrar.afterSingletonsInstantiated();

        // THEN
        verify(scheduler).scheduleJob(any(JobDetail.class), anySet(), eq(true));
    }

    @Test
    void given_existingTriggerWithSameInterval_when_registering_then_scheduleIsKept()
            throws Exception {
        // GIVEN
        Trigger existing = PeriodicJobRegistrar.trigger(job);
        when(scheduler.getTrigger(TriggerKey.triggerKey("test.job", PeriodicJobRegistrar.GROUP)))
                .thenReturn(existing);
        PeriodicJobRegistrar registrar = new PeriodicJobRegistrar(scheduler, jobs);

        // WHEN
        registrar.afterSingletonsInstantiated();

        // THEN
        verify(scheduler, never()).scheduleJob(any(JobDetail.class), anySet(), eq(true));
    }

    @Test
    void given_jobThatNoLongerExists_when_registering_then_itIsDeleted() throws Exception {
        // GIVEN
        JobKey stale = JobKey.jobKey("removed.job", PeriodicJobRegistrar.GROUP);
        JobKey current = JobKey.jobKey("test.job", PeriodicJobRegistrar.GROUP);
        when(scheduler.getJobKeys(GroupMatcher.jobGroupEquals(PeriodicJobRegistrar.GROUP)))
                .thenReturn(Set.of(stale, current));
        PeriodicJobRegistrar registrar = new PeriodicJobRegistrar(scheduler, jobs);

        // WHEN
        registrar.afterSingletonsInstantiated();

        // THEN
        verify(scheduler).deleteJob(stale);
        verify(scheduler, never()).deleteJob(current);
    }

    @Test
    void given_registeredAndFailingAndUnknownJobs_when_executing_then_onlyKnownJobsRun() {
        // GIVEN
        PeriodicJob failing =
                job(
                        "test.failing",
                        Duration.ofMinutes(1),
                        () -> {
                            throw new IllegalStateException("boom");
                        });
        PeriodicJobExecution execution =
                new PeriodicJobExecution(new PeriodicJobs(List.of(job, failing)));

        // WHEN
        execution.executeInternal(context("test.job"));
        execution.executeInternal(context("test.failing"));
        execution.executeInternal(context("test.removed"));

        // THEN
        assertThat(runs).hasValue(1);
    }

    private static JobExecutionContext context(String name) {
        JobExecutionContext context = mock(JobExecutionContext.class);
        JobDataMap data = new JobDataMap();
        data.put(PeriodicJobExecution.JOB_NAME, name);
        when(context.getMergedJobDataMap()).thenReturn(data);

        return context;
    }

    private static PeriodicJob job(String name, Duration interval, Runnable action) {
        return new PeriodicJob() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public Duration interval() {
                return interval;
            }

            @Override
            public void run() {
                action.run();
            }
        };
    }
}
