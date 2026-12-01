// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.service;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.any;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.common.network.DestinationPolicy;
import com.libreoutbox.webhooks.config.WebhookProperties;
import com.libreoutbox.webhooks.engine.WebhookSignature;
import com.libreoutbox.webhooks.model.WebhookResult;
import com.libreoutbox.webhooks.model.WebhookTarget;
import com.libreoutbox.webhooks.validation.WebhookUrlValidator;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WebhookDispatcherTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final String SECRET = "a-sufficiently-long-secret";
    private static final Instant NOW = Instant.parse("2026-11-28T10:15:30Z");

    @RegisterExtension
    static final WireMockExtension SERVER =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    private final WebhookEndpointService endpoints = mock(WebhookEndpointService.class);
    private WebhookDispatcher dispatcher = dispatcher(true, Duration.ofSeconds(5));

    @AfterEach
    void close() {
        dispatcher.close();
    }

    @Test
    void given_signedEndpoint_when_deliver_then_jsonIsPostedWithSignatureAndDeliveryId() {
        // GIVEN
        target("/hooks", SECRET);
        SERVER.stubFor(post("/hooks").willReturn(aResponse().withStatus(204)));
        UUID deliveryId = UUID.randomUUID();

        // WHEN
        WebhookResult result =
                dispatcher.deliver(
                        WORKSPACE,
                        "crm",
                        "post",
                        Map.of("contact", Map.of("email", "a@example.com")),
                        deliveryId);

        // THEN
        assertThat(result).isEqualTo(WebhookResult.success(204));
        SERVER.verify(
                postRequestedFor(urlEqualTo("/hooks"))
                        .withHeader("Content-Type", equalTo("application/json"))
                        .withHeader("User-Agent", equalTo("LibreOutbox"))
                        .withHeader("X-LibreOutbox-Delivery", equalTo(deliveryId.toString()))
                        .withHeader("X-LibreOutbox-Signature", matching("t=\\d+,v1=[0-9a-f]{64}"))
                        .withRequestBody(
                                equalToJson("{\"contact\":{\"email\":\"a@example.com\"}}")));
        LoggedRequest request = SERVER.findAll(postRequestedFor(urlEqualTo("/hooks"))).getFirst();
        assertThat(request.getHeader("X-LibreOutbox-Signature"))
                .isEqualTo(
                        WebhookSignature.header(
                                SECRET, NOW.getEpochSecond(), request.getBodyAsString()));
    }

    @Test
    void given_unsignedEndpoint_when_deliver_then_noSignatureHeader() {
        // GIVEN
        target("/hooks", null);
        SERVER.stubFor(
                any(urlEqualTo("/hooks"))
                        .willReturn(aResponse().withStatus(200).withBody("x".repeat(100_000))));

        // WHEN
        WebhookResult result = dispatcher.deliver(WORKSPACE, "crm", "PUT", null);

        // THEN
        assertThat(result.succeeded()).isTrue();
        assertThat(
                        SERVER.findAll(anyRequestedFor(urlEqualTo("/hooks")))
                                .getFirst()
                                .containsHeader("X-LibreOutbox-Signature"))
                .isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "500, true, WEBHOOK_SERVER_ERROR",
        "503, true, WEBHOOK_SERVER_ERROR",
        "429, true, WEBHOOK_THROTTLED",
        "408, true, WEBHOOK_THROTTLED",
        "400, false, WEBHOOK_REJECTED",
        "404, false, WEBHOOK_REJECTED"
    })
    void given_errorStatus_when_deliver_then_classified(
            int status, boolean retryable, String code) {
        // GIVEN
        target("/hooks", null);
        SERVER.stubFor(post("/hooks").willReturn(aResponse().withStatus(status)));

        // WHEN
        WebhookResult result = dispatcher.deliver(WORKSPACE, "crm", "POST", Map.of());

        // THEN
        assertThat(result).isEqualTo(WebhookResult.failure(status, retryable, code));
    }

    @Test
    void given_redirect_when_deliver_then_notFollowedAndPermanent() {
        // GIVEN
        target("/hooks", null);
        SERVER.stubFor(
                post("/hooks")
                        .willReturn(
                                aResponse()
                                        .withStatus(302)
                                        .withHeader("Location", "http://169.254.169.254/latest")));
        SERVER.stubFor(any(urlEqualTo("/latest")).willReturn(aResponse().withStatus(200)));

        // WHEN
        WebhookResult result = dispatcher.deliver(WORKSPACE, "crm", "POST", Map.of());

        // THEN
        assertThat(result)
                .isEqualTo(WebhookResult.failure(302, false, "WEBHOOK_REDIRECT_NOT_FOLLOWED"));
        assertThat(SERVER.findAll(anyRequestedFor(urlEqualTo("/latest")))).isEmpty();
    }

    @Test
    void
            given_privateAddressAndPrivateNetworksDisallowed_when_deliver_then_forbiddenWithoutRequest() {
        // GIVEN
        dispatcher.close();
        dispatcher = dispatcher(false, Duration.ofSeconds(5));
        when(endpoints.target(WORKSPACE, "crm"))
                .thenReturn(
                        Optional.of(
                                new WebhookTarget(
                                        UUID.randomUUID(),
                                        "https://127.0.0.1:" + SERVER.getPort() + "/hooks",
                                        null)));

        // WHEN
        WebhookResult result = dispatcher.deliver(WORKSPACE, "crm", "POST", Map.of());

        // THEN
        assertThat(result)
                .isEqualTo(WebhookResult.failure(0, false, "WEBHOOK_DESTINATION_FORBIDDEN"));
        assertThat(SERVER.findAll(anyRequestedFor(urlEqualTo("/hooks")))).isEmpty();
    }

    @Test
    void given_slowEndpoint_when_deliver_then_retryableTimeout() {
        // GIVEN
        dispatcher.close();
        dispatcher = dispatcher(true, Duration.ofMillis(300));
        target("/slow", null);
        SERVER.stubFor(post("/slow").willReturn(aResponse().withStatus(200).withFixedDelay(2000)));

        // WHEN
        WebhookResult result = dispatcher.deliver(WORKSPACE, "crm", "POST", Map.of());

        // THEN
        assertThat(result).isEqualTo(WebhookResult.failure(0, true, "WEBHOOK_TIMEOUT"));
    }

    @Test
    void given_endpointStreamingItsBodySlowly_when_deliver_then_statusDecidesWithoutWaiting()
            throws Exception {
        // GIVEN
        dispatcher.close();
        dispatcher = dispatcher(true, Duration.ofMillis(500));

        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread.ofVirtual().start(() -> answerWithSlowBody(server));
            when(endpoints.target(WORKSPACE, "crm"))
                    .thenReturn(
                            Optional.of(
                                    new WebhookTarget(
                                            UUID.randomUUID(),
                                            "http://127.0.0.1:" + server.getLocalPort() + "/slow",
                                            null)));
            long started = System.nanoTime();

            // WHEN
            WebhookResult result = dispatcher.deliver(WORKSPACE, "crm", "POST", Map.of());

            // THEN
            assertThat(result.succeeded()).isTrue();
            assertThat(Duration.ofNanos(System.nanoTime() - started))
                    .isLessThan(Duration.ofSeconds(5));
        }
    }

    /** Sends the status and headers at once, then one body byte every 100 ms for 20 seconds. */
    private static void answerWithSlowBody(ServerSocket server) {
        try (Socket socket = server.accept()) {
            OutputStream out = socket.getOutputStream();
            out.write(
                    "HTTP/1.1 200 OK\r\nContent-Length: 200\r\n\r\n"
                            .getBytes(StandardCharsets.US_ASCII));
            out.flush();

            for (int i = 0; i < 200; i++) {
                Thread.sleep(100);
                out.write('x');
                out.flush();
            }
        } catch (IOException | InterruptedException exception) {
            // The client closed the connection without reading the body.
        }
    }

    @Test
    void given_unreachableEndpoint_when_deliver_then_retryableProviderFailure() throws Exception {
        // GIVEN
        int closedPort;

        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        when(endpoints.target(WORKSPACE, "crm"))
                .thenReturn(
                        Optional.of(
                                new WebhookTarget(
                                        UUID.randomUUID(),
                                        "http://127.0.0.1:" + closedPort + "/",
                                        null)));

        // WHEN
        WebhookResult result = dispatcher.deliver(WORKSPACE, "crm", "POST", Map.of());

        // THEN
        assertThat(result).isEqualTo(WebhookResult.failure(0, true, "WEBHOOK_CONNECTION_FAILED"));
    }

    @Test
    void given_disallowedMethod_when_deliver_then_permanentWithoutLookup() {
        // WHEN
        WebhookResult result = dispatcher.deliver(WORKSPACE, "crm", "DELETE", Map.of());

        // THEN
        assertThat(result).isEqualTo(WebhookResult.failure(0, false, "WEBHOOK_METHOD_NOT_ALLOWED"));
    }

    @Test
    void given_unknownEndpoint_when_deliver_then_permanentNotFound() {
        // GIVEN
        when(endpoints.target(WORKSPACE, "missing")).thenReturn(Optional.empty());

        // WHEN
        WebhookResult result = dispatcher.deliver(WORKSPACE, "missing", "POST", Map.of());

        // THEN
        assertThat(result).isEqualTo(WebhookResult.failure(0, false, "WEBHOOK_ENDPOINT_NOT_FOUND"));
    }

    @Test
    void given_oversizedPayload_when_deliver_then_permanentWithoutRequest() {
        // GIVEN
        target("/hooks", null);

        // WHEN
        WebhookResult result =
                dispatcher.deliver(WORKSPACE, "crm", "POST", Map.of("blob", "x".repeat(300_000)));

        // THEN
        assertThat(result).isEqualTo(WebhookResult.failure(0, false, "WEBHOOK_PAYLOAD_TOO_LARGE"));
        assertThat(SERVER.findAll(anyRequestedFor(urlEqualTo("/hooks")))).isEmpty();
    }

    private void target(String path, String secret) {
        when(endpoints.target(WORKSPACE, "crm"))
                .thenReturn(
                        Optional.of(
                                new WebhookTarget(
                                        UUID.randomUUID(), SERVER.baseUrl() + path, secret)));
    }

    private WebhookDispatcher dispatcher(boolean allowPrivate, Duration timeout) {
        LibreOutboxProperties properties =
                TestProperties.withNetwork(
                        new LibreOutboxProperties.Network(allowPrivate, timeout, timeout));

        return new WebhookDispatcher(
                endpoints,
                new WebhookUrlValidator(new DestinationPolicy(properties), properties),
                new WebhookProperties(262_144),
                properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }
}
