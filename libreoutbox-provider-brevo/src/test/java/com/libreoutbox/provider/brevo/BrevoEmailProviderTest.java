// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FailureKind;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.provider.brevo.autoconfigure.BrevoProviderAutoConfiguration;
import com.libreoutbox.provider.brevo.client.BrevoAddress;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class BrevoEmailProviderTest {
    @RegisterExtension
    static final WireMockExtension BREVO =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    private final BrevoEmailProvider provider =
            BrevoTestSupport.provider(BREVO.getPort(), Duration.ofSeconds(5));
    private final EmailConnection connection =
            BrevoTestSupport.connection(BrevoTestSupport.API_KEY, null, true);

    @Test
    void given_email_when_send_then_requestCarriesCorrelationAndNoStandardHeaders() {
        // GIVEN
        stub(
                aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"messageId\":\"<m1@relay>\"}"));
        OutboundEmail email =
                OutboundEmail.from(
                        connection,
                        "0f8b3a52-6d0e-4a52-9d8e-1f2a3b4c5d6e",
                        "ada@example.com",
                        "Hi",
                        "<p>Hi</p>",
                        "Hi",
                        Map.of(
                                OutboundEmail.MESSAGE_ID,
                                "<x@example.org>",
                                OutboundEmail.LIST_UNSUBSCRIBE,
                                "<https://example.org/u/t>"));

        // WHEN
        List<SendResult> results = provider.send(connection, List.of(email));

        // THEN
        assertThat(results).containsExactly(SendResult.accepted("<m1@relay>"));
        BREVO.verify(
                postRequestedFor(urlEqualTo("/v3/smtp/email"))
                        .withHeader("api-key", equalTo(BrevoTestSupport.API_KEY))
                        .withHeader("X-Sib-Sandbox", equalTo("drop"))
                        .withRequestBody(
                                matchingJsonPath(
                                        "$.headers['X-Mailin-custom']",
                                        equalTo(
                                                "libreoutbox-message-id:0f8b3a52-6d0e-4a52-9d8e-1f2a3b4c5d6e")))
                        .withRequestBody(
                                matchingJsonPath(
                                        "$.headers.idempotencyKey",
                                        equalTo("0f8b3a52-6d0e-4a52-9d8e-1f2a3b4c5d6e")))
                        .withRequestBody(
                                matchingJsonPath(
                                        "$.headers['List-Unsubscribe']",
                                        equalTo("<https://example.org/u/t>")))
                        .withRequestBody(matchingJsonPath("$.headers['Message-ID']", absent()))
                        .withRequestBody(
                                matchingJsonPath("$.to[0].email", equalTo("ada@example.com")))
                        .withRequestBody(
                                matchingJsonPath("$.replyTo.email", equalTo("reply@example.org")))
                        .withRequestBody(matchingJsonPath("$.sender.name", equalTo("Example"))));
    }

    static Stream<Arguments> errors() {
        return Stream.of(
                Arguments.of(
                        aResponse().withStatus(401),
                        "BREVO_AUTHENTICATION_FAILED",
                        FailureKind.PERMANENT,
                        null),
                Arguments.of(
                        aResponse().withStatus(403),
                        "BREVO_FORBIDDEN",
                        FailureKind.PERMANENT,
                        null),
                Arguments.of(
                        aResponse().withStatus(429).withHeader("Retry-After", "7"),
                        "BREVO_RATE_LIMITED",
                        FailureKind.TEMPORARY,
                        Duration.ofSeconds(7)),
                Arguments.of(
                        aResponse().withStatus(429).withHeader("x-sib-ratelimit-reset", "3"),
                        "BREVO_RATE_LIMITED",
                        FailureKind.TEMPORARY,
                        Duration.ofSeconds(3)),
                Arguments.of(
                        aResponse().withStatus(429),
                        "BREVO_RATE_LIMITED",
                        FailureKind.TEMPORARY,
                        null),
                Arguments.of(
                        json(400, "{\"code\":\"not_enough_credits\",\"message\":\"x\"}"),
                        "BREVO_NOT_ENOUGH_CREDITS",
                        FailureKind.TEMPORARY,
                        null),
                Arguments.of(
                        json(
                                400,
                                "{\"code\":\"invalid_parameter\",\"message\":\"email ada@example.com invalid\"}"),
                        "BREVO_REQUEST_REJECTED",
                        FailureKind.PERMANENT,
                        null),
                Arguments.of(
                        aResponse().withStatus(404),
                        "BREVO_REQUEST_REJECTED",
                        FailureKind.PERMANENT,
                        null),
                Arguments.of(
                        aResponse().withStatus(502),
                        "BREVO_UNAVAILABLE",
                        FailureKind.TEMPORARY,
                        null));
    }

    @ParameterizedTest
    @MethodSource("errors")
    void given_brevoError_when_send_then_normalizedFailure(
            ResponseDefinitionBuilder response,
            String code,
            FailureKind kind,
            Duration retryAfter) {
        // GIVEN
        stub(response);

        // WHEN
        List<SendResult> results = provider.send(connection, List.of(email()));

        // THEN
        assertThat(results.get(0))
                .isInstanceOfSatisfying(
                        SendResult.Failed.class,
                        failed -> {
                            SendFailure failure = failed.failure();
                            assertThat(failure.code()).isEqualTo(code);
                            assertThat(failure.kind()).isEqualTo(kind);
                            assertThat(failure.retryAfter()).isEqualTo(retryAfter);
                            assertThat(failure.message()).doesNotContain("ada@");
                        });
    }

    @Test
    void given_slowBrevo_when_send_then_temporaryTimeout() {
        // GIVEN
        BrevoEmailProvider impatient =
                BrevoTestSupport.provider(BREVO.getPort(), Duration.ofMillis(300));
        stub(aResponse().withStatus(201).withFixedDelay(3000));

        // WHEN
        List<SendResult> results = impatient.send(connection, List.of(email()));

        // THEN
        assertThat(results.get(0))
                .isInstanceOfSatisfying(
                        SendResult.Failed.class,
                        failed -> {
                            assertThat(failed.failure().code()).isEqualTo("BREVO_TIMEOUT");
                            assertThat(failed.failure().kind()).isEqualTo(FailureKind.TEMPORARY);
                        });
    }

    @Test
    void given_emptyResponseBody_when_send_then_acceptedWithReferenceId() {
        // GIVEN
        stub(aResponse().withStatus(201));

        // WHEN
        List<SendResult> results = provider.send(connection, List.of(email()));

        // THEN
        assertThat(results).containsExactly(SendResult.accepted("libreoutbox:ref-1"));
    }

    @Test
    void given_missingApiKeyOrUnreachableApi_when_send_then_failedWithoutLeakingSecrets()
            throws IOException {
        // GIVEN
        EmailConnection keyless = BrevoTestSupport.connection(null, null, false);
        int closedPort;

        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = socket.getLocalPort();
        }

        BrevoEmailProvider unreachable =
                BrevoTestSupport.provider(closedPort, Duration.ofSeconds(1));

        // WHEN
        List<SendResult> withoutKey = provider.send(keyless, List.of(email()));
        List<SendResult> offline = unreachable.send(connection, List.of(email()));

        // THEN
        assertThat(((SendResult.Failed) withoutKey.get(0)).failure().code())
                .isEqualTo("BREVO_CONFIGURATION_INVALID");
        assertThat(((SendResult.Failed) offline.get(0)).failure().code())
                .isEqualTo("BREVO_UNAVAILABLE");
        assertThat(BrevoEmailProvider.request(email()).toString())
                .doesNotContain("ada@", "Hi there");
        assertThat(new BrevoAddress("ada@example.com", null).toString()).doesNotContain("ada");
    }

    @Test
    void given_unexpectedClientFailureForOneEmail_when_send_then_onlyThatEmailFails() {
        // GIVEN
        BrevoEmailProvider failingOnce =
                new BrevoEmailProvider(
                        (apiKey, sandbox, request) -> {
                            if (request.to().getFirst().email().startsWith("ada@")) {
                                throw new IllegalStateException("unexpected");
                            }

                            return null;
                        },
                        2);
        OutboundEmail other =
                OutboundEmail.from(
                        connection, "ref-2", "bob@example.com", "Hi", "<p>Hi</p>", null, Map.of());

        // WHEN
        List<SendResult> results = failingOnce.send(connection, List.of(email(), other));

        // THEN
        assertThat(results).doesNotContainNull();
        assertThat(((SendResult.Failed) results.get(0)).failure().code())
                .isEqualTo("BREVO_UNAVAILABLE");
        assertThat(results.get(1)).isEqualTo(SendResult.accepted("libreoutbox:ref-2"));
    }

    @Test
    void given_module_when_contextStarts_then_providerRegistered() {
        // GIVEN
        var runner =
                new ApplicationContextRunner()
                        .withConfiguration(
                                AutoConfigurations.of(BrevoProviderAutoConfiguration.class))
                        .withPropertyValues("libreoutbox.providers.brevo.concurrency=2");

        // WHEN
        // THEN
        runner.run(context -> {
            assertThat(context).hasSingleBean(BrevoEmailProvider.class);
            assertThat(context.getBean(BrevoProviderProperties.class).baseUrl())
                    .hasToString("https://api.brevo.com/v3");
        });
    }

    private static ResponseDefinitionBuilder json(int status, String body) {
        return aResponse()
                .withStatus(status)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }

    private static void stub(ResponseDefinitionBuilder response) {
        BREVO.stubFor(post(urlEqualTo("/v3/smtp/email")).willReturn(response));
    }

    private OutboundEmail email() {
        return OutboundEmail.from(
                connection, "ref-1", "ada@example.com", "Hi there", "<p>Hi</p>", null, Map.of());
    }
}
