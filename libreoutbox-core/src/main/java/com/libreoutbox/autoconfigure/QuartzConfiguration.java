// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.scheduling.PeriodicJob;
import java.util.List;
import org.quartz.Scheduler;
import org.springframework.boot.quartz.autoconfigure.SchedulerFactoryBeanCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Clustered Quartz on the shared database ({@code quartz} schema, tables created by Liquibase).
 * Every node has a scheduler so features can submit jobs from anywhere, but only nodes with the
 * {@code scheduler} role start it and therefore execute jobs; those nodes also register the {@link
 * PeriodicJob} beans.
 */
@Configuration(proxyBeanMethods = false)
class QuartzConfiguration {
    @Bean
    SchedulerFactoryBeanCustomizer libreOutboxQuartzRoleCustomizer(
            LibreOutboxProperties properties) {
        return factory -> {
            if (!properties.hasRole(NodeRole.SCHEDULER)) {
                factory.setAutoStartup(false);
            }
        };
    }

    @Bean
    PeriodicJobs libreOutboxPeriodicJobs(List<PeriodicJob> jobs) {
        return new PeriodicJobs(jobs);
    }

    @Bean
    @ConditionalOnNodeRole(NodeRole.SCHEDULER)
    PeriodicJobRegistrar libreOutboxPeriodicJobRegistrar(Scheduler scheduler, PeriodicJobs jobs) {
        return new PeriodicJobRegistrar(scheduler, jobs);
    }
}
