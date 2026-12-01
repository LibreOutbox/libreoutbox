// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.common.scheduling.PeriodicJob;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.quartz.JobBuilder;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.SimpleScheduleBuilder;
import org.quartz.SimpleTrigger;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.quartz.TriggerKey;
import org.quartz.impl.matchers.GroupMatcher;
import org.springframework.beans.factory.SmartInitializingSingleton;

/**
 * Registers every {@link PeriodicJob} with the clustered scheduler. An existing trigger with the
 * same interval is kept, so restarting nodes does not shift the schedule; a changed interval
 * replaces it. Jobs of the group that no longer exist (removed or renamed) are deleted, so they
 * stop firing. Concurrent registration by several nodes is safe because the job store serializes it
 * and replacement is idempotent.
 */
@Slf4j
class PeriodicJobRegistrar implements SmartInitializingSingleton {
    static final String GROUP = "libreoutbox-periodic";

    private final Scheduler scheduler;
    private final PeriodicJobs jobs;

    PeriodicJobRegistrar(Scheduler scheduler, PeriodicJobs jobs) {
        this.scheduler = scheduler;
        this.jobs = jobs;
    }

    @Override
    public void afterSingletonsInstantiated() {
        for (PeriodicJob job : jobs.all()) {
            register(job);
        }

        removeStaleJobs();
    }

    private void removeStaleJobs() {
        try {
            for (JobKey key : scheduler.getJobKeys(GroupMatcher.jobGroupEquals(GROUP))) {
                if (jobs.find(key.getName()).isEmpty()) {
                    scheduler.deleteJob(key);
                    log.info("Removed periodic job {} that no longer exists", key.getName());
                }
            }
        } catch (SchedulerException exception) {
            throw new IllegalStateException("Cannot remove stale periodic jobs", exception);
        }
    }

    private void register(PeriodicJob job) {
        try {
            if (isScheduledWith(job)) {
                return;
            }

            scheduler.scheduleJob(jobDetail(job), Set.of(trigger(job)), true);
            log.info("Scheduled periodic job {} every {}", job.name(), job.interval());
        } catch (SchedulerException exception) {
            throw new IllegalStateException(
                    "Cannot schedule periodic job " + job.name(), exception);
        }
    }

    private boolean isScheduledWith(PeriodicJob job) throws SchedulerException {
        Trigger existing = scheduler.getTrigger(TriggerKey.triggerKey(job.name(), GROUP));

        return existing instanceof SimpleTrigger simple
                && simple.getRepeatInterval() == job.interval().toMillis();
    }

    static JobDetail jobDetail(PeriodicJob job) {
        return JobBuilder.newJob(PeriodicJobExecution.class)
                .withIdentity(JobKey.jobKey(job.name(), GROUP))
                .usingJobData(PeriodicJobExecution.JOB_NAME, job.name())
                .storeDurably()
                .build();
    }

    static Trigger trigger(PeriodicJob job) {
        Duration interval = job.interval();

        return TriggerBuilder.newTrigger()
                .withIdentity(TriggerKey.triggerKey(job.name(), GROUP))
                .forJob(JobKey.jobKey(job.name(), GROUP))
                .startAt(Date.from(Instant.now().plus(interval)))
                .withSchedule(
                        SimpleScheduleBuilder.simpleSchedule()
                                .withIntervalInMilliseconds(interval.toMillis())
                                .repeatForever()
                                .withMisfireHandlingInstructionNextWithRemainingCount())
                .build();
    }
}
