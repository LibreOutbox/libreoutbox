// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.roles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.campaigns.service.CampaignDispatcher;
import com.libreoutbox.messaging.service.DeliveryWorker;
import com.libreoutbox.sequences.engine.WebhookStepWorker;
import com.libreoutbox.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.quartz.Scheduler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {"libreoutbox.roles=api", "spring.quartz.auto-startup=true"})
class ApiNodeIntegrationTest extends IntegrationTest {
    @Autowired private ApplicationContext context;
    @Autowired private Scheduler scheduler;

    @Test
    void given_apiNode_when_callingApi_then_served() throws Exception {
        // WHEN
        var result = mvc.perform(get("/api/v1/setup/status"));

        // THEN
        result.andExpect(status().isOk());
    }

    @Test
    void given_apiNode_when_inspectingBeans_then_noConsumersAndSchedulerNotStarted()
            throws Exception {
        // WHEN
        boolean started = scheduler.isStarted();

        // THEN
        assertThat(started).isFalse();
        assertThat(context.getBeansOfType(DeliveryWorker.class)).isEmpty();
        assertThat(context.getBeansOfType(WebhookStepWorker.class)).isEmpty();
        assertThat(context.getBeansOfType(CampaignDispatcher.class)).isEmpty();
        assertThat(context.containsBean("libreOutboxPeriodicJobRegistrar")).isFalse();
    }
}
