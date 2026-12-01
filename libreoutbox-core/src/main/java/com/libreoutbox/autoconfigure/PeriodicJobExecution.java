// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.common.scheduling.PeriodicJob;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.springframework.scheduling.quartz.QuartzJobBean;

/**
 * The Quartz job behind every {@link PeriodicJob}: finds the bean by the name stored in the job
 * data and runs it. Spring creates an instance per execution with constructor injection. Failures
 * are logged (exception type only, messages may contain data) and never unschedule the job.
 */
@Slf4j
@DisallowConcurrentExecution
class PeriodicJobExecution extends QuartzJobBean {
    static final String JOB_NAME = "periodicJob";

    private final PeriodicJobs jobs;

    PeriodicJobExecution(PeriodicJobs jobs) {
        this.jobs = jobs;
    }

    @Override
    protected void executeInternal(JobExecutionContext context) {
        String name = context.getMergedJobDataMap().getString(JOB_NAME);
        Optional<PeriodicJob> job = jobs.find(name);

        if (job.isEmpty()) {
            log.warn("Periodic job {} is scheduled but no longer exists", name);

            return;
        }

        try {
            job.get().run();
        } catch (RuntimeException exception) {
            log.warn("Periodic job {} failed: {}", name, exception.getClass().getName());
        }
    }
}
