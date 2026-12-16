// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRequest;
import com.libreoutbox.provider.api.FeedbackType;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.provider.api.SettingsValidator;
import com.libreoutbox.provider.testkit.EmailProviderContractTest;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.http.ExecutableHttpRequest;
import software.amazon.awssdk.http.HttpExecuteRequest;
import software.amazon.awssdk.http.HttpExecuteResponse;
import software.amazon.awssdk.http.SdkHttpClient;
import software.amazon.awssdk.http.SdkHttpResponse;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SendEmailResponse;

class AwsSesProviderTest extends EmailProviderContractTest {
    static final String REGION = "eu-central-1";
    static final String TOPIC = "arn:aws:sns:eu-central-1:123456789012:outbox";
    static final EmailConnection CONNECTION =
            new EmailConnection(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    "AWS_SES",
                    "sender@example.org",
                    "Sender, Inc.",
                    "reply@example.org",
                    Map.of("region", REGION, "topicArn", TOPIC, "configurationSet", "outbox"),
                    Map.of("accessKeyId", "example-id", "secretAccessKey", "example-secret"));
    private final AtomicInteger count = new AtomicInteger();
    private final SdkHttpClient http = mock(SdkHttpClient.class);
    private final AwsClients clients = new AwsClients(new AwsSesProviderProperties(4, 2, 5), http);
    private final SnsCertificates certificates = mock(SnsCertificates.class);
    private final AwsSesEmailProvider provider = new AwsSesEmailProvider(clients, certificates, 4);
    private final AtomicInteger active = new AtomicInteger();
    private final AtomicInteger peak = new AtomicInteger();
    private int latency;
    private int status = 200;
    private String errorCode = "Unknown";
    private volatile HttpExecuteRequest last;
    private boolean confirmation;

    @BeforeEach
    void stub() {
        when(http.prepareRequest(any()))
                .thenAnswer(call -> {
                    last = call.getArgument(0);
                    ExecutableHttpRequest exchange = mock(ExecutableHttpRequest.class);
                    when(exchange.call()).thenAnswer(ignored -> response());
                    return exchange;
                });
    }

    private HttpExecuteResponse response() throws IOException {
        int n = count.incrementAndGet();
        if (latency > 0) {
            peak.accumulateAndGet(active.incrementAndGet(), Math::max);
            try {
                Thread.sleep(latency);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException(interrupted);
            } finally {
                active.decrementAndGet();
            }
        }
        if (status == 0) {
            throw new IOException("timeout");
        }
        String body =
                status == 200
                        ? "{\"MessageId\":\"ses-" + n + "\"}"
                        : "{\"message\":\"private reply\"}";
        if (confirmation) {
            body =
                    "<ConfirmSubscriptionResponse xmlns=\"http://sns.amazonaws.com/doc/2010-03-31/\"><ConfirmSubscriptionResult><SubscriptionArn>arn:aws:sns:eu-central-1:123456789012:outbox:subscription</SubscriptionArn></ConfirmSubscriptionResult></ConfirmSubscriptionResponse>";
        }
        return HttpExecuteResponse.builder()
                .response(
                        SdkHttpResponse.builder()
                                .statusCode(status)
                                .putHeader("x-amzn-errortype", errorCode)
                                .putHeader(
                                        "Content-Type",
                                        confirmation ? "text/xml" : "application/json")
                                .build())
                .responseBody(
                        AbortableInputStream.create(
                                new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8))))
                .build();
    }

    @AfterEach
    void close() {
        provider.close();
    }

    @Override
    protected AwsSesEmailProvider provider() {
        return provider;
    }

    @Override
    protected EmailConnection connection() {
        return CONNECTION;
    }

    @Override
    protected Optional<EmailConnection> givenTemporaryFailure() {
        status = 503;
        return Optional.of(connection());
    }

    @Override
    protected Optional<FeedbackSamples> feedbackSamples() {
        try {
            when(certificates.key(REGION, SnsSamples.URL, false))
                    .thenReturn(SnsSamples.publicKey());
            var envelope =
                    SnsSamples.signed(
                            "Notification", SnsSamples.event("Delivery", "delivery").toString());
            var authentic = SnsSamples.request(envelope);
            var unsigned = SnsSamples.request(envelope.put("Signature", "invalid"));
            return Optional.of(
                    new FeedbackSamples(
                            connection(),
                            authentic,
                            List.of(FeedbackType.DELIVERED),
                            unsigned,
                            new FeedbackRequest(Map.of(), new byte[0])));
        } catch (GeneralSecurityException | FeedbackRejectedException failure) {
            throw new IllegalStateException(failure);
        }
    }

    // No givenRejectedRecipient fixture: SES MessageRejected is message-wide.
    // Recipient-specific hard bounces arrive asynchronously through SNS.

    @Override
    protected int receivedCount() {
        return count.get();
    }

    @Test
    void given_subscriptionToken_when_confirm_then_usesSignedRegionalApi() throws Exception {
        // GIVEN
        confirmation = true;

        // WHEN
        clients.confirm(connection(), "confirmation-token");

        // THEN
        assertThat(last.httpRequest().host()).isEqualTo("sns.eu-central-1.amazonaws.com");
        assertThat(last.httpRequest().firstMatchingHeader("Authorization")).isPresent();
        try (var input = last.contentStreamProvider().orElseThrow().newStream()) {
            assertThat(new String(input.readAllBytes(), StandardCharsets.UTF_8))
                    .contains(
                            "AuthenticateOnUnsubscribe=true",
                            "Token=confirmation-token",
                            "Action=ConfirmSubscription");
        }
    }

    @Test
    void given_personalizedMessage_when_send_then_signsAndPreservesOneClickHeaders()
            throws Exception {
        // GIVEN
        OutboundEmail email =
                OutboundEmail.from(
                        connection(),
                        UUID.randomUUID().toString(),
                        "recipient@example.org",
                        "Subject",
                        "<a href='https://example.org/u'>Leave</a><a href='https://example.org/news'>Read</a>",
                        null,
                        Map.of(
                                "Message-ID",
                                "ignored",
                                "List-Unsubscribe",
                                "<https://example.org/u>",
                                "List-Unsubscribe-Post",
                                "List-Unsubscribe=One-Click"),
                        false,
                        true,
                        url -> url.endsWith("/u"));

        // WHEN
        var results = provider.send(connection(), List.of(email));

        // THEN
        assertThat(results).containsExactly(SendResult.accepted("ses-1"));
        assertThat(last.httpRequest().host()).isEqualTo("email.eu-central-1.amazonaws.com");
        assertThat(last.httpRequest().firstMatchingHeader("Authorization"))
                .hasValueSatisfying(value -> assertThat(value).contains("Credential=example-id/"));
        try (var input = last.contentStreamProvider().orElseThrow().newStream()) {
            String body = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            assertThat(body)
                    .contains(
                            email.reference(),
                            "List-Unsubscribe-Post",
                            "ses:no-track",
                            "reply@example.org",
                            "\"ClickTrackingEnabled\":\"ENABLED\"",
                            "\"OpenTrackingEnabled\":\"DISABLED\"")
                    .doesNotContain("ignored", "example-secret");
        }
    }

    @ParameterizedTest
    @CsvSource({
        "400,LimitExceededException,SES_QUOTA_EXCEEDED,true",
        "400,SendingPausedException,SES_SENDING_PAUSED,true",
        "400,AccountSuspendedException,SES_ACCOUNT_SUSPENDED,true",
        "403,AccountSuspendedException,SES_ACCOUNT_SUSPENDED,true",
        "403,AccessDeniedException,SES_FORBIDDEN,false",
        "400,TooManyRequestsException,SES_RATE_LIMITED,true",
        "400,ThrottlingException,SES_RATE_LIMITED,true",
        "400,Throttling,SES_RATE_LIMITED,true",
        "400,MessageRejected,SES_REJECTED,false",
        "0,Unknown,SES_UNAVAILABLE,true",
        "403,Unknown,SES_FORBIDDEN,false",
        "404,Unknown,SES_NOT_FOUND,false",
        "400,Unknown,SES_REJECTED,false",
        "429,Unknown,SES_RATE_LIMITED,true",
        "503,Unknown,SES_UNAVAILABLE,true",
        "408,Unknown,SES_UNAVAILABLE,true"
    })
    void given_awsFailure_when_send_then_classifiesWithoutSdkRetries(
            int code, String awsCode, String expected, boolean retry) {
        // GIVEN
        status = code;
        errorCode = awsCode;

        // WHEN
        var failure =
                ((SendResult.Failed)
                                provider.send(connection(), emails(connection(), 1)).getFirst())
                        .failure();

        // THEN
        assertThat(count.get()).isEqualTo(1);
        assertThat(failure.code()).isEqualTo(expected);
        assertThat(failure.retryable()).isEqualTo(retry);
        assertThat(failure.message()).doesNotContain("private reply");
    }

    @Test
    void given_invalidConfiguration_when_validate_then_rejectsRegionAndSetMismatch() {
        // GIVEN
        var settings =
                Map.of("region", "us-east-1", "configurationSet", "bad name", "topicArn", TOPIC);

        // WHEN
        var result =
                SettingsValidator.validate(provider.descriptor(), settings, connection().secrets());

        // THEN
        assertThat(result.violations()).hasSize(2);
        assertThatThrownBy(() -> clients.ses("invalid"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * A 100-email SDK batch with simulated 5 ms responses and four slots took 235 ms in a Java 25
     * Docker test run with JaCoCo. This measures the local mock transport, excluding AWS latency.
     */
    @Test
    void given_fullBatch_when_send_then_boundsConcurrency() {
        // GIVEN
        var batch = emails(connection(), provider.descriptor().maxBatchSize());
        latency = 5;

        // WHEN
        var results = provider.send(connection(), batch);

        // THEN
        assertThat(peak.get()).isBetween(1, 4);
        assertThat(count.get()).isEqualTo(batch.size());
        assertThat(results).hasSize(batch.size()).allMatch(SendResult.Accepted.class::isInstance);
    }

    @Test
    void given_parallelBatches_when_send_then_shareNodeLimit() throws Exception {
        // GIVEN
        var batch = emails(connection(), 24);
        latency = 10;

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            // WHEN
            var first = executor.submit(() -> provider.send(connection(), batch));
            var second = executor.submit(() -> provider.send(connection(), batch));

            // THEN
            assertThat(first.get()).hasSize(batch.size());
            assertThat(second.get()).hasSize(batch.size());
            assertThat(count.get()).isEqualTo(2 * batch.size());
            assertThat(peak.get()).isBetween(1, 4);
        }
    }

    @Test
    void given_largeBatchInFlight_when_smallBatchArrives_then_itDoesNotWaitForTheWholeBatch()
            throws Exception {
        // GIVEN
        var large = emails(connection(), provider.descriptor().maxBatchSize());
        var small = emails(connection(), 1);
        latency = 5;

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> provider.send(connection(), large));
            while (count.get() < 8) {
                Thread.onSpinWait();
            }

            // WHEN
            var second = executor.submit(() -> provider.send(connection(), small));
            var results = second.get();
            int sentWhenSmallFinished = count.get();

            // THEN
            assertThat(results).singleElement().isInstanceOf(SendResult.Accepted.class);
            assertThat(sentWhenSmallFinished).isLessThan(large.size() / 2);
            assertThat(first.get()).hasSize(large.size());
            assertThat(peak.get()).isBetween(1, 4);
        }
    }

    @Test
    void given_workerDiesMidBatch_when_send_then_otherResultsAreKept() {
        // GIVEN
        var ses = mock(SesV2Client.class);
        var failing = mock(AwsClients.class);
        when(failing.ses(any())).thenReturn(ses);
        AtomicInteger calls = new AtomicInteger();
        when(ses.sendEmail(any(SendEmailRequest.class)))
                .thenAnswer(invocation -> {
                    if (calls.getAndIncrement() == 0) {
                        throw new AssertionError("worker failure");
                    }

                    return SendEmailResponse.builder().messageId("id").build();
                });
        var single = new AwsSesEmailProvider(failing, certificates, 1);

        // WHEN
        var results = single.send(connection(), emails(connection(), 3));

        // THEN
        assertThat(results).hasSize(3);
        assertThat(results.getFirst())
                .isInstanceOfSatisfying(
                        SendResult.Failed.class,
                        failed ->
                                assertThat(failed.failure().code()).isEqualTo("SES_NOT_ATTEMPTED"));
    }

    @Test
    void given_internalLinks_when_request_then_preservesOriginalMarkup() {
        // GIVEN
        String html =
                "<!--[if mso]><table><![endif]-->\r\n"
                        + "<A HREF='https://example.org/u?a=1&amp;b=2'>Leave</A>"
                        + "<a href=/news>Read</a><a ses:no-track href=/u>Leave</a>"
                        + "<a  href='/u'>Unsubscribe</a>&nbsp;";
        var email =
                OutboundEmail.from(
                        connection(),
                        "ref",
                        "to@example.org",
                        "Hi",
                        html,
                        null,
                        Map.of(),
                        false,
                        true,
                        url -> url.equals("/u") || url.endsWith("?a=1&b=2"));

        // WHEN
        String result =
                AwsSesMessages.request(connection(), email).content().simple().body().html().data();

        // THEN
        assertThat(result)
                .isEqualTo(
                        html.replace("<A HREF", "<A ses:no-track HREF")
                                .replace("<a  href", "<a ses:no-track  href"));
    }

    @Test
    void given_testCopy_when_request_then_disablesBothTrackers() {
        // GIVEN
        var email =
                new OutboundEmail(
                        "ref",
                        "from@example.com",
                        null,
                        null,
                        "to@example.com",
                        "Hello",
                        "<p>Hi</p>",
                        "Hi",
                        Map.of());

        // WHEN
        var request = AwsSesMessages.request(connection(), email);

        // THEN
        assertThat(request.configurationOverrides().tracking().clickTrackingEnabledAsString())
                .isEqualTo("DISABLED");
        assertThat(request.configurationOverrides().tracking().openTrackingEnabledAsString())
                .isEqualTo("DISABLED");
        assertThat(request.content().simple().body().text().data()).isEqualTo("Hi");
        assertThat(request.fromEmailAddress()).isEqualTo("from@example.com");
    }
}
