// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

class SequenceWebhookIntegrationTest extends SequenceTestBase {
    @RegisterExtension
    static final WireMockExtension SERVER =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    private UUID setUp(Api.Session owner) throws Exception {
        mvc.perform(
                        owner.post("/api/v1/webhook-endpoints")
                                .content(
                                        Bodies.json(
                                                "key", "crm",
                                                "name", "CRM",
                                                "url", SERVER.baseUrl() + "/hook")))
                .andExpect(status().isCreated());

        return activeSequence(
                owner,
                "notify",
                definition(
                        eventTrigger("lead.created"),
                        "ONCE",
                        steps(
                                "call",
                                Map.of(
                                        "type", "WEBHOOK", "webhook", "crm", "method", "PUT",
                                        "next", "ok", "failed", "ko"),
                                "ok",
                                Map.of("type", "EXIT", "reason", "delivered"),
                                "ko",
                                Map.of("type", "EXIT", "reason", "failed"))));
    }

    @Test
    void given_receivingEndpoint_when_run_then_payloadDeliveredAndNextBranch() throws Exception {
        // GIVEN
        SERVER.stubFor(post(urlEqualTo("/hook")).willReturn(aResponse().withStatus(500)));
        SERVER.stubFor(put(urlEqualTo("/hook")).willReturn(aResponse().withStatus(204)));
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId = setUp(owner);
        UUID ada = contact(owner, "ada@example.com", Map.of());

        // WHEN
        track(owner, "lead.created", ada, null);
        runDue();

        // THEN
        Map<String, Object> run = onlyRun(owner, sequenceId);
        assertThat(run.get("exitReason")).isEqualTo("delivered");
        assertThat(outcomes(run)).containsExactly("call:DELIVERED", "ok:EXITED");
        SERVER.verify(
                putRequestedFor(urlEqualTo("/hook"))
                        .withRequestBody(
                                matchingJsonPath("$.contact.email", equalTo("ada@example.com")))
                        .withRequestBody(matchingJsonPath("$.sequence.key", equalTo("notify")))
                        .withRequestBody(
                                matchingJsonPath("$.event.name", equalTo("lead.created"))));
        SERVER.verify(0, postRequestedFor(urlEqualTo("/hook")));
    }

    @Test
    void given_failingEndpoint_when_retriesExhausted_then_failedBranch() throws Exception {
        // GIVEN
        SERVER.stubFor(put(urlEqualTo("/hook")).willReturn(aResponse().withStatus(503)));
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId = setUp(owner);
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "lead.created", ada, null);
        runDue();
        assertThat(onlyRun(owner, sequenceId).get("status")).isEqualTo("ACTIVE");

        // WHEN
        advance(Duration.ofMinutes(2));
        advance(Duration.ofMinutes(6));
        advance(Duration.ofMinutes(16));

        // THEN
        Map<String, Object> run = onlyRun(owner, sequenceId);
        assertThat(run.get("exitReason")).isEqualTo("failed");
        assertThat(outcomes(run))
                .containsExactly(
                        "call:RETRYING",
                        "call:RETRYING",
                        "call:RETRYING",
                        "call:FAILED",
                        "ko:EXITED");
        SERVER.verify(
                4,
                putRequestedFor(urlEqualTo("/hook"))
                        .withHeader(
                                "X-LibreOutbox-Delivery",
                                equalTo(
                                        SERVER.findAll(putRequestedFor(urlEqualTo("/hook")))
                                                .getFirst()
                                                .getHeader("X-LibreOutbox-Delivery"))));
    }
}
