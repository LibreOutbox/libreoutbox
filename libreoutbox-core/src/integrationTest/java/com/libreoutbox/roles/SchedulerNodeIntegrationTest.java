// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.roles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.messaging.service.DeliveryWorker;
import com.libreoutbox.support.IntegrationTest;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.impl.matchers.GroupMatcher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {"libreoutbox.roles=scheduler", "spring.quartz.auto-startup=true"})
class SchedulerNodeIntegrationTest extends IntegrationTest {
    @Autowired private ApplicationContext context;
    @Autowired private Scheduler scheduler;

    @Test
    void given_schedulerNode_when_started_then_periodicJobsAreRegisteredInTheClusteredStore()
            throws Exception {
        // WHEN
        Set<String> jobs =
                scheduler.getJobKeys(GroupMatcher.jobGroupEquals("libreoutbox-periodic")).stream()
                        .map(JobKey::getName)
                        .collect(Collectors.toSet());

        // THEN
        assertThat(scheduler.isStarted()).isTrue();
        assertThat(scheduler.getMetaData().isJobStoreClustered()).isTrue();
        assertThat(jobs)
                .contains(
                        "identity.session-cleanup",
                        "identity.login-throttle-cleanup",
                        "messaging.content-retention",
                        "sequences.schedules");
    }

    @Test
    void given_schedulerNode_when_inspecting_then_noApiAndNoConsumers() throws Exception {
        // WHEN
        var result = mvc.perform(get("/api/v1/setup/status"));

        // THEN
        result.andExpect(status().isNotFound());
        assertThat(context.getBeansOfType(DeliveryWorker.class)).isEmpty();
    }
}
