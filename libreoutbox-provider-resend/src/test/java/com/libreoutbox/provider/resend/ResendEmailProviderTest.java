// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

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
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FailureKind;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.provider.resend.autoconfigure.ResendProviderAutoConfiguration;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ResendEmailProviderTest {
    private static final String SINGLE_PATH = "/emails";
    private static final String BATCH_PATH = "/emails/batch";
    private static final String CONFLICT =
            "{\"statusCode\":409,\"name\":\"invalid_idempotent_request\",\"message\":\"x\"}";

    @RegisterExtension
    static final WireMockExtension RESEND =
            WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

    private final ResendEmailProvider provider =
            ResendTestSupport.provider(RESEND.getPort(), Duration.ofSeconds(5), 1);
    private final EmailConnection single = connection(ResendSettings.SINGLE);
    private final EmailConnection batch = connection(ResendSettings.BATCH);

    @Test
    void given_email_when_sendSingle_then_requestCarriesKeyTagAndHeaders() {
        // GIVEN
        stub(SINGLE_PATH, json(200, "{\"id\":\"id-1\"}"));
        OutboundEmail email =
                OutboundEmail.from(
                        single,
                        "ref-1",
                        "ada@example.com",
                        "Hi",
                        "<p>Hi</p>",
                        null,
                        Map.of(
                                OutboundEmail.MESSAGE_ID,
                                "<x@example.org>",
                                OutboundEmail.LIST_UNSUBSCRIBE,
                                "<https://example.org/u/t>"));

        // WHEN
        List<SendResult> results = provider.send(single, List.of(email));

        // THEN
        assertThat(results).containsExactly(SendResult.accepted("id-1"));
        RESEND.verify(
                postRequestedFor(urlEqualTo(SINGLE_PATH))
                        .withHeader("Authorization", equalTo("Bearer re_test_key"))
                        .withHeader("User-Agent", equalTo("LibreOutbox"))
                        .withHeader("Idempotency-Key", equalTo("ref-1"))
                        .withRequestBody(
                                matchingJsonPath("$.from", equalTo("Example <hello@example.org>")))
                        .withRequestBody(matchingJsonPath("$.to[0]", equalTo("ada@example.com")))
                        .withRequestBody(
                                matchingJsonPath("$.reply_to", equalTo("reply@example.org")))
                        .withRequestBody(matchingJsonPath("$.text", equalTo("")))
                        .withRequestBody(
                                matchingJsonPath(
                                        "$.tags[0].name", equalTo("libreoutbox_message_id")))
                        .withRequestBody(matchingJsonPath("$.tags[0].value", equalTo("ref-1")))
                        .withRequestBody(
                                matchingJsonPath(
                                        "$.headers['List-Unsubscribe']",
                                        equalTo("<https://example.org/u/t>")))
                        .withRequestBody(matchingJsonPath("$.headers['Message-ID']", absent())));
    }

    static Stream<Arguments> errors() {
        return Stream.of(
                error(401, "validation_error", "RESEND_AUTHENTICATION_FAILED", null),
                error(403, "validation_error", "RESEND_FORBIDDEN", null),
                error(422, "invalid_parameter", "RESEND_REQUEST_REJECTED", null),
                error(400, "validation_error", "RESEND_REQUEST_REJECTED", null),
                error(408, "timeout", "RESEND_TIMEOUT", null),
                error(409, "concurrent_idempotent_requests", "RESEND_BUSY", Duration.ofSeconds(5)),
                error(429, "rate_limit_exceeded", "RESEND_RATE_LIMITED", Duration.ofSeconds(1)),
                error(429, "daily_quota_exceeded", "RESEND_QUOTA_EXCEEDED", Duration.ofHours(6)),
                error(429, "monthly_quota_exceeded", "RESEND_QUOTA_EXCEEDED", null),
                error(500, "application_error", "RESEND_UNAVAILABLE", null));
    }

    private static Arguments error(int status, String name, String code, Duration retryAfter) {
        FailureKind kind =
                status == 408 || status == 409 || status >= 429
                        ? FailureKind.TEMPORARY
                        : FailureKind.PERMANENT;

        return Arguments.of(status, name, code, kind, retryAfter);
    }

    @ParameterizedTest
    @MethodSource("errors")
    void given_resendError_when_send_then_normalizedFailure(
            int status, String name, String code, FailureKind kind, Duration retryAfter) {
        // GIVEN
        stub(
                SINGLE_PATH,
                json(
                        status,
                        "{\"statusCode\":"
                                + status
                                + ",\"message\":\"ada@example.com\",\"name\":\""
                                + name
                                + "\"}"));

        // WHEN
        SendFailure failure = failure(provider.send(single, emails(1)).getFirst());

        // THEN
        assertThat(failure.code()).isEqualTo(code);
        assertThat(failure.kind()).isEqualTo(kind);
        assertThat(failure.retryAfter()).isEqualTo(retryAfter);
        assertThat(failure.message()).doesNotContain("ada@");
    }

    @ParameterizedTest
    @CsvSource({"retry-after, 7, 7", "ratelimit-reset, 3, 3", "retry-after, 0, 1", "x, 9, 1"})
    void given_rateLimitHeaders_when_send_then_waitsAsAsked(
            String header, String value, long seconds) {
        // GIVEN
        stub(SINGLE_PATH, aResponse().withStatus(429).withHeader(header, value));

        // WHEN
        SendFailure failure = failure(provider.send(single, emails(1)).getFirst());

        // THEN
        assertThat(failure.retryAfter()).isEqualTo(Duration.ofSeconds(seconds));
    }

    @Test
    void given_rateLimit_when_sendingSeveral_then_theRestIsNotSubmitted() {
        // GIVEN
        stub(SINGLE_PATH, aResponse().withStatus(429));

        // WHEN
        List<SendResult> results = provider.send(single, emails(5));

        // THEN
        assertThat(results)
                .hasSize(5)
                .allSatisfy(result ->
                        assertThat(failure(result).code()).isEqualTo("RESEND_RATE_LIMITED"));
        RESEND.verify(1, postRequestedFor(urlEqualTo(SINGLE_PATH)));
    }

    @Test
    void given_oneInvalidEmail_when_sendingSeveral_then_theOthersAreSent() {
        // GIVEN
        stub(SINGLE_PATH, json(200, "{\"id\":\"id-1\"}"));
        RESEND.stubFor(
                post(urlEqualTo(SINGLE_PATH))
                        .withHeader("Idempotency-Key", equalTo("ref-0"))
                        .willReturn(aResponse().withStatus(422)));

        // WHEN
        List<SendResult> results = provider.send(single, emails(2));

        // THEN
        assertThat(failure(results.get(0)).code()).isEqualTo("RESEND_REQUEST_REJECTED");
        assertThat(results.get(1)).isEqualTo(SendResult.accepted("id-1"));
    }

    @ParameterizedTest
    @CsvSource({"SINGLE, /emails", "BATCH, /emails/batch"})
    void given_unclearFirstAnswer_when_send_then_sameRequestIsRepeatedOnce(
            String mode, String path) {
        // GIVEN
        String body = "{\"id\":\"id-0\",\"data\":[{\"id\":\"id-0\"},{\"id\":\"id-1\"}]}";
        RESEND.stubFor(
                post(urlEqualTo(path))
                        .inScenario("unclear")
                        .whenScenarioStateIs(Scenario.STARTED)
                        .willReturn(aResponse().withStatus(502))
                        .willSetStateTo("up"));
        RESEND.stubFor(
                post(urlEqualTo(path))
                        .inScenario("unclear")
                        .whenScenarioStateIs("up")
                        .willReturn(json(200, body)));
        int count = ResendSettings.BATCH.equals(mode) ? 2 : 1;

        // WHEN
        List<SendResult> results = provider.send(connection(mode), emails(count));

        // THEN
        assertThat(results.getFirst()).isEqualTo(SendResult.accepted("id-0"));
        var requests = RESEND.findAll(postRequestedFor(urlEqualTo(path)));
        assertThat(requests).hasSize(2);
        assertThat(requests.get(1).getBodyAsString()).isEqualTo(requests.get(0).getBodyAsString());
        assertThat(requests.get(1).getHeader("Idempotency-Key"))
                .isEqualTo(requests.get(0).getHeader("Idempotency-Key"));
    }

    @Test
    void given_requestAcceptedEarlier_when_sendAgain_then_acceptedByReference() {
        // GIVEN
        stub(SINGLE_PATH, json(409, CONFLICT));
        stub(BATCH_PATH, json(409, CONFLICT));

        // WHEN
        List<SendResult> one = provider.send(single, emails(1));
        List<SendResult> several = provider.send(batch, emails(2));

        // THEN
        assertThat(one).containsExactly(SendResult.accepted("libreoutbox:ref-0"));
        assertThat(several)
                .containsExactly(
                        SendResult.accepted("libreoutbox:ref-0"),
                        SendResult.accepted("libreoutbox:ref-1"));
    }

    @Test
    void given_batchMode_when_send_then_oneRequestWithPermissiveValidation() {
        // GIVEN
        stub(BATCH_PATH, json(200, "{\"data\":[{\"id\":\"a\"},{\"id\":\"b\"},{\"id\":\"c\"}]}"));

        // WHEN
        List<SendResult> results = provider.send(batch, emails(3));

        // THEN
        assertThat(results)
                .containsExactly(
                        SendResult.accepted("a"),
                        SendResult.accepted("b"),
                        SendResult.accepted("c"));
        RESEND.verify(
                1,
                postRequestedFor(urlEqualTo(BATCH_PATH))
                        .withHeader("x-batch-validation", equalTo("permissive"))
                        .withHeader("Idempotency-Key", equalTo(ResendMessages.batchKey(emails(3))))
                        .withRequestBody(matchingJsonPath("$[2].tags[0].value", equalTo("ref-2"))));
        RESEND.verify(0, postRequestedFor(urlEqualTo(SINGLE_PATH)));
    }

    static Stream<Arguments> partialResponses() {
        return Stream.of(
                Arguments.of("[{\"id\":\"a\"},{\"id\":\"c\"}]", "a", "c"),
                Arguments.of("[{\"id\":\"a\"},{\"id\":\"\"},{\"id\":\"c\"}]", "a", "c"),
                Arguments.of("[{\"id\":\"a\"}]", "libreoutbox:ref-0", "libreoutbox:ref-2"));
    }

    @ParameterizedTest
    @MethodSource("partialResponses")
    void given_batchWithInvalidEmail_when_send_then_idsMatchTheirEmails(
            String data, String first, String third) {
        // GIVEN
        stub(
                BATCH_PATH,
                json(
                        200,
                        "{\"data\":"
                                + data
                                + ",\"errors\":[{\"index\":1,\"message\":\"bad ada@example.com\"}]}"));

        // WHEN
        List<SendResult> results = provider.send(batch, emails(3));

        // THEN
        assertThat(results.get(0)).isEqualTo(SendResult.accepted(first));
        assertThat(failure(results.get(1)).code()).isEqualTo("RESEND_REQUEST_REJECTED");
        assertThat(results.get(2)).isEqualTo(SendResult.accepted(third));
    }

    @Test
    void given_batchRefusedAsInvalid_when_send_then_emailsAreSentOneByOne() {
        // GIVEN
        stub(BATCH_PATH, aResponse().withStatus(422));
        stub(SINGLE_PATH, json(200, "{\"id\":\"id-1\"}"));

        // WHEN
        List<SendResult> results = provider.send(batch, emails(2));

        // THEN
        assertThat(results)
                .containsExactly(SendResult.accepted("id-1"), SendResult.accepted("id-1"));
        RESEND.verify(2, postRequestedFor(urlEqualTo(SINGLE_PATH)));
    }

    @Test
    void given_batchRateLimitedOrAnsweredEmpty_when_send_then_sameResultForEveryEmail() {
        // GIVEN
        stub(BATCH_PATH, aResponse().withStatus(429));

        // WHEN
        List<SendResult> limited = provider.send(batch, emails(2));
        stub(BATCH_PATH, aResponse().withStatus(200));
        List<SendResult> empty = provider.send(batch, emails(2));

        // THEN
        assertThat(limited)
                .allSatisfy(result ->
                        assertThat(failure(result).code()).isEqualTo("RESEND_RATE_LIMITED"));
        assertThat(empty)
                .containsExactly(
                        SendResult.accepted("libreoutbox:ref-0"),
                        SendResult.accepted("libreoutbox:ref-1"));
        RESEND.verify(0, postRequestedFor(urlEqualTo(SINGLE_PATH)));
    }

    @Test
    void given_slowUnreachableOrUnconfiguredApi_when_send_then_safeFailures() throws IOException {
        // GIVEN
        stub(SINGLE_PATH, aResponse().withStatus(200).withFixedDelay(2000));
        ResendEmailProvider impatient =
                ResendTestSupport.provider(RESEND.getPort(), Duration.ofMillis(200), 1);
        int closedPort;

        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = socket.getLocalPort();
        }

        ResendEmailProvider unreachable =
                ResendTestSupport.provider(closedPort, Duration.ofSeconds(1), 1);
        EmailConnection keyless = ResendTestSupport.connection(null, null, ResendSettings.SINGLE);

        // WHEN
        SendFailure slow = failure(impatient.send(single, emails(1)).getFirst());
        SendFailure offline = failure(unreachable.send(single, emails(1)).getFirst());
        SendFailure withoutKey = failure(provider.send(keyless, emails(1)).getFirst());

        // THEN
        assertThat(slow.code()).isEqualTo("RESEND_TIMEOUT");
        assertThat(offline.code()).isEqualTo("RESEND_UNAVAILABLE");
        assertThat(withoutKey.code()).isEqualTo("RESEND_CONFIGURATION_INVALID");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "|a@b.c",
                "Zoë Stern|Zoë Stern <a@b.c>",
                "Acme, Inc.|\"Acme, Inc.\" <a@b.c>",
                "The \"A\" Team|\"The \\\"A\\\" Team\" <a@b.c>",
                "x <y@z.org>|\"x <y@z.org>\" <a@b.c>"
            })
    void given_displayName_when_sender_then_quotedWhenNeeded(String name, String expected) {
        // WHEN
        String sender = ResendMessages.sender(name, "a@b.c");

        // THEN
        assertThat(sender).isEqualTo(expected);
    }

    @Test
    void given_sameMessagesInAnotherOrder_when_batchKey_then_sameKey() {
        // GIVEN
        List<OutboundEmail> emails = emails(3);

        // WHEN
        String key = ResendMessages.batchKey(emails);

        // THEN
        assertThat(ResendMessages.batchKey(emails.reversed())).isEqualTo(key);
        assertThat(ResendMessages.batchKey(emails.subList(0, 2))).isNotEqualTo(key);
        assertThat(key).hasSizeLessThanOrEqualTo(256);
        assertThat(ResendMessages.request(emails.getFirst()).toString()).doesNotContain("user0@");
    }

    @Test
    void given_sendingMode_when_defaultSendsPerSecond_then_onlySingleModeIsLimited() {
        // WHEN
        OptionalInt byDefault = provider.defaultSendsPerSecond(Map.of());
        OptionalInt inBatches =
                provider.defaultSendsPerSecond(
                        Map.of(ResendSettings.SENDING_MODE, ResendSettings.BATCH));

        // THEN
        assertThat(byDefault).hasValue(10);
        assertThat(inBatches).isEmpty();
    }

    @Test
    void given_module_when_contextStarts_then_providerRegistered() {
        // GIVEN
        var runner =
                new ApplicationContextRunner()
                        .withConfiguration(
                                AutoConfigurations.of(ResendProviderAutoConfiguration.class));

        // WHEN
        // THEN
        runner.run(context -> {
            assertThat(context).hasSingleBean(ResendEmailProvider.class);
            assertThat(context.getBean(ResendProviderProperties.class).baseUrl())
                    .hasToString("https://api.resend.com");
        });
    }

    private static EmailConnection connection(String mode) {
        return ResendTestSupport.connection(ResendTestSupport.API_KEY, null, mode);
    }

    private static SendFailure failure(SendResult result) {
        assertThat(result).isInstanceOf(SendResult.Failed.class);

        return ((SendResult.Failed) result).failure();
    }

    private static ResponseDefinitionBuilder json(int status, String body) {
        return aResponse()
                .withStatus(status)
                .withHeader("Content-Type", "application/json")
                .withBody(body);
    }

    private static void stub(String path, ResponseDefinitionBuilder response) {
        RESEND.stubFor(post(urlEqualTo(path)).willReturn(response));
    }

    private List<OutboundEmail> emails(int count) {
        return Stream.iterate(0, index -> index + 1)
                .limit(count)
                .map(index ->
                        OutboundEmail.from(
                                single,
                                "ref-" + index,
                                "user" + index + "@example.com",
                                "Hi there",
                                "<p>Hi</p>",
                                null,
                                Map.of()))
                .toList();
    }
}
