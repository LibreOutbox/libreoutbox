// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.libreoutbox.common.json.Json;
import com.libreoutbox.support.Api;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/**
 * An unavailable renderer delays mail instead of failing it, and blocks template saves with a
 * temporary error. The renderer is a WireMock stand-in here (its own application context).
 */
class RendererOutageIntegrationTest extends MessagingTestBase {
    private static final String TOKEN = "integration-test-renderer-token-0001";
    private static final WireMockServer RENDERER = started();

    @DynamicPropertySource
    static void renderer(DynamicPropertyRegistry registry) {
        registry.add("libreoutbox.renderer.url", () -> "http://127.0.0.1:" + RENDERER.port());
        registry.add("libreoutbox.renderer.token", () -> TOKEN);
        registry.add("libreoutbox.renderer.max-attempts", () -> "1");
    }

    @BeforeEach
    void resetRenderer() {
        RENDERER.resetAll();
    }

    @Test
    void given_rendererDownAtSendTime_when_delivering_then_theMessageStaysQueuedWithoutAnAttempt()
            throws Exception {
        // GIVEN
        RENDERER.stubFor(
                post("/v1/validate")
                        .willReturn(
                                json(
                                        200,
                                        "{\"valid\":true,\"errors\":[],\"variables\":[],\"partials\":[]}")));
        RENDERER.stubFor(
                post("/v1/render")
                        .willReturn(
                                json(
                                                503,
                                                "{\"error\":{\"code\":\"RENDERER_UNAVAILABLE\",\"message\":\"m\"}}")
                                        .withHeader("Retry-After", "1")));
        Api.Session owner = api.setup("owner@example.com");
        smtpProvider(owner);
        welcomeTemplate(owner);
        UUID id = sendOk(owner, "welcome", "ada@example.com");

        // WHEN
        worker.processQueueOnce();

        // THEN
        Map<String, Object> message = message(owner, id);
        assertThat(message).containsEntry("status", "QUEUED").containsEntry("attempts", 0);
        assertThat(message.get("errorCode")).isEqualTo("RENDERER_UNAVAILABLE");
        assertThat(message.get("nextAttemptAt")).isNotNull();
        assertThat(SMTP.getReceivedMessages()).isEmpty();
        RENDERER.verify(
                postRequestedFor(urlEqualTo("/v1/render"))
                        .withHeader("Authorization", matching("Bearer " + TOKEN))
                        .withHeader(
                                "traceparent",
                                matching("00-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}")));
    }

    @Test
    void given_rendererDown_when_saveTemplate_then_serviceUnavailable() throws Exception {
        // GIVEN
        RENDERER.stubFor(
                post("/v1/validate")
                        .willReturn(
                                json(
                                        503,
                                        "{\"error\":{\"code\":\"RENDERER_BUSY\",\"message\":\"m\"}}")));
        Api.Session owner = api.setup("owner@example.com");

        // WHEN
        ResultActions result =
                mvc.perform(
                        owner.post("/api/v1/templates")
                                .content(
                                        Json.write(
                                                Map.of(
                                                        "key", "welcome",
                                                        "name", "Welcome",
                                                        "category", "TRANSACTIONAL",
                                                        "subject", "Hi",
                                                        "html", "<p>Hi</p>"))));

        // THEN
        result.andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("SERVICE_UNAVAILABLE"));
    }

    private static ResponseDefinitionBuilder json(int status, String body) {
        return aResponse()
                .withStatus(status)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }

    private static WireMockServer started() {
        WireMockServer server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        server.start();

        return server;
    }
}
