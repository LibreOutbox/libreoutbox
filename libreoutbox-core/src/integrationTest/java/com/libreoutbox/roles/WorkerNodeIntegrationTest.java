// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.roles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.campaigns.service.CampaignDispatcher;
import com.libreoutbox.identity.api.SetupController;
import com.libreoutbox.mcp.engine.McpToolCatalog;
import com.libreoutbox.messaging.service.DeliveryWorker;
import com.libreoutbox.sequences.engine.WebhookStepWorker;
import com.libreoutbox.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "libreoutbox.roles=worker")
class WorkerNodeIntegrationTest extends IntegrationTest {
    @Autowired private ApplicationContext context;

    @Test
    void given_workerNode_when_callingApi_then_notFound() throws Exception {
        // WHEN
        var result = mvc.perform(get("/api/v1/setup/status"));

        // THEN
        result.andExpect(status().isNotFound());
    }

    @Test
    void given_workerNode_when_callingMcp_then_notServed() throws Exception {
        // GIVEN
        // WHEN
        var result =
                mvc.perform(
                        post("/mcp")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}"));

        // THEN
        result.andExpect(status().is4xxClientError());
        assertThat(context.getBeansOfType(McpToolCatalog.class)).isEmpty();
    }

    @Test
    void given_workerNode_when_probingHealth_then_internalEndpointsAreServed() throws Exception {
        // WHEN
        var result = mvc.perform(get("/internal/health/readiness"));

        // THEN
        result.andExpect(status().isOk());
    }

    @Test
    void given_workerNode_when_inspectingBeans_then_consumersRunAndControllersAreAbsent() {
        // WHEN
        boolean controllers = !context.getBeansOfType(SetupController.class).isEmpty();

        // THEN
        assertThat(controllers).isFalse();
        assertThat(context.getBeansOfType(DeliveryWorker.class)).hasSize(1);
        assertThat(context.getBeansOfType(WebhookStepWorker.class)).hasSize(1);
        assertThat(context.getBeansOfType(CampaignDispatcher.class)).hasSize(1);
        assertThat(context.containsBean("libreOutboxPeriodicJobRegistrar")).isFalse();
    }
}
