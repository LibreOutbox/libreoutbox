// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.testkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.FailureKind;
import com.libreoutbox.provider.api.FeedbackEvent;
import com.libreoutbox.provider.api.FeedbackHandler;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRequest;
import com.libreoutbox.provider.api.FeedbackType;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.provider.api.SettingField;
import com.libreoutbox.provider.api.SettingType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The behaviour every email provider module must show. A provider's test class extends it, starts
 * whatever backend it needs (an SMTP server, an HTTP stub) and implements the fixture methods; the
 * tests here then verify the SPI contract: descriptor rules, one ordered result per email,
 * retryable batch failures, no secrets or content in failures, and stable, authenticated feedback
 * parsing.
 */
public abstract class EmailProviderContractTest {
    /** Recipient domain of the contract emails; failures must never mention their addresses. */
    protected static final String RECIPIENT_DOMAIN = "contract.example.org";

    /** The provider under test. */
    protected abstract EmailProvider provider();

    /** A connection that works against the test backend. */
    protected abstract EmailConnection connection();

    /** Makes the backend accept every email (for example by stubbing an HTTP API). */
    protected void givenBackendAccepts() {
        // Real test servers accept by default.
    }

    /**
     * A connection, or backend state, for which every submission fails temporarily (unreachable
     * server, HTTP 503); empty only for providers that cannot fail (such as a console logger).
     */
    protected abstract Optional<EmailConnection> givenTemporaryFailure();

    /** How many emails the backend has received so far. */
    protected abstract int receivedCount();

    /**
     * A recipient the backend rejects permanently, when the backend can simulate it; the provider
     * must then report {@link FailureKind#RECIPIENT_REJECTED} for that email only.
     */
    protected Optional<String> givenRejectedRecipient() {
        return Optional.empty();
    }

    /** Webhook samples, for providers with feedback. */
    protected Optional<FeedbackSamples> feedbackSamples() {
        return Optional.empty();
    }

    @Test
    void given_descriptor_when_inspected_then_followsTheSpiRules() {
        // GIVEN
        ProviderDescriptor descriptor = provider().descriptor();

        // WHEN
        List<SettingField> secrets =
                descriptor.settings().stream().filter(SettingField::secret).toList();

        // THEN
        assertThat(provider().type()).isEqualTo(descriptor.type());
        assertThat(descriptor.type()).matches(ProviderDescriptor.TYPE);
        assertThat(descriptor.displayName()).isNotBlank();
        assertThat(secrets)
                .allSatisfy(field -> assertThat(field.type()).isEqualTo(SettingType.STRING));
        assertThat(connection().type()).isEqualTo(descriptor.type());
    }

    @Test
    void given_batch_when_send_then_oneAcceptedResultPerEmailInOrder() {
        // GIVEN
        givenBackendAccepts();
        int before = receivedCount();
        List<OutboundEmail> emails =
                emails(connection(), Math.min(3, provider().descriptor().maxBatchSize()));

        // WHEN
        List<SendResult> results = provider().send(connection(), emails);

        // THEN
        assertThat(results)
                .hasSize(emails.size())
                .allSatisfy(result -> assertThat(result).isInstanceOf(SendResult.Accepted.class));
        assertThat(
                        results.stream()
                                .map(result -> ((SendResult.Accepted) result).providerMessageId())
                                .distinct())
                .hasSize(emails.size());
        assertThat(receivedCount() - before).isEqualTo(emails.size());
    }

    @Test
    void given_emptyBatch_when_send_then_noResults() {
        // WHEN
        List<SendResult> results = provider().send(connection(), List.of());

        // THEN
        assertThat(results).isEmpty();
    }

    @Test
    void given_temporaryFailure_when_send_then_everyEmailFailsRetryablyWithoutLeakingData() {
        // GIVEN
        Optional<EmailConnection> failing = givenTemporaryFailure();
        assumeTrue(failing.isPresent(), "the provider cannot fail");
        EmailConnection connection = failing.get();
        List<OutboundEmail> emails =
                emails(connection, Math.min(2, provider().descriptor().maxBatchSize()));

        // WHEN
        List<SendResult> results = provider().send(connection, emails);

        // THEN
        assertThat(results)
                .hasSize(emails.size())
                .allSatisfy(result -> {
                    assertThat(result).isInstanceOf(SendResult.Failed.class);
                    var failure = ((SendResult.Failed) result).failure();
                    assertThat(failure.kind()).isEqualTo(FailureKind.TEMPORARY);
                    assertThat(failure.message())
                            .doesNotContain(RECIPIENT_DOMAIN, "Contract subject");
                    connection
                            .secrets()
                            .values()
                            .forEach(
                                    secret -> assertThat(failure.message()).doesNotContain(secret));
                });
    }

    @Test
    void given_rejectedRecipient_when_send_then_onlyThatEmailIsAHardBounce() {
        // GIVEN
        Optional<String> rejected = givenRejectedRecipient();
        assumeTrue(rejected.isPresent(), "the backend cannot simulate recipient rejections");
        givenBackendAccepts();
        List<OutboundEmail> emails = new ArrayList<>(emails(connection(), 1));
        emails.add(email(connection(), rejected.get(), "rejected"));

        // WHEN
        List<SendResult> results = provider().send(connection(), emails);

        // THEN
        assertThat(results.get(0)).isInstanceOf(SendResult.Accepted.class);
        assertThat(results.get(1))
                .isInstanceOfSatisfying(
                        SendResult.Failed.class,
                        failed ->
                                assertThat(failed.failure().kind())
                                        .isEqualTo(FailureKind.RECIPIENT_REJECTED));
    }

    @Test
    void given_authenticWebhook_when_parse_then_normalizedStableEvents() throws Exception {
        // GIVEN
        FeedbackSamples samples = requireFeedback();
        FeedbackHandler handler = provider().feedback().orElseThrow();

        // WHEN
        List<FeedbackEvent> first = handler.parse(samples.connection(), samples.authentic());
        List<FeedbackEvent> second = handler.parse(samples.connection(), samples.authentic());

        // THEN
        assertThat(first)
                .extracting(FeedbackEvent::type)
                .containsExactlyElementsOf(samples.expectedTypes());
        assertThat(second)
                .extracting(FeedbackEvent::eventId)
                .containsExactlyElementsOf(first.stream().map(FeedbackEvent::eventId).toList());
        assertThat(first)
                .allSatisfy(event ->
                        assertThat(Stream.of(event.providerMessageId(), event.reference()))
                                .as("events identify their message")
                                .anyMatch(Objects::nonNull));
    }

    @Test
    void given_unauthenticatedWebhook_when_parse_then_rejected() {
        // GIVEN
        FeedbackSamples samples = requireFeedback();
        assumeTrue(samples.unauthenticated() != null, "the provider has no authenticity proof");

        // WHEN
        FeedbackRejectedException failure =
                catchThrowableOfType(
                        FeedbackRejectedException.class,
                        () ->
                                provider()
                                        .feedback()
                                        .orElseThrow()
                                        .parse(samples.connection(), samples.unauthenticated()));

        // THEN
        assertThat(failure.reason()).isEqualTo(FeedbackRejectedException.Reason.UNAUTHENTICATED);
    }

    @Test
    void given_malformedWebhook_when_parse_then_rejected() {
        // GIVEN
        FeedbackSamples samples = requireFeedback();

        // WHEN
        FeedbackRejectedException failure =
                catchThrowableOfType(
                        FeedbackRejectedException.class,
                        () ->
                                provider()
                                        .feedback()
                                        .orElseThrow()
                                        .parse(samples.connection(), samples.malformed()));

        // THEN
        assertThat(failure.reason()).isEqualTo(FeedbackRejectedException.Reason.MALFORMED);
    }

    /** Emails to the contract recipient domain with unique references. */
    protected static List<OutboundEmail> emails(EmailConnection connection, int count) {
        List<OutboundEmail> emails = new ArrayList<>();

        for (int index = 0; index < count; index++) {
            emails.add(email(connection, "contract" + index + "@" + RECIPIENT_DOMAIN, "n" + index));
        }

        return emails;
    }

    /** One email with a {@code Message-ID} derived from a random reference. */
    protected static OutboundEmail email(EmailConnection connection, String to, String suffix) {
        String reference = UUID.randomUUID().toString();

        return OutboundEmail.from(
                connection,
                reference,
                to,
                "Contract subject " + suffix,
                "<p>Contract body " + suffix + "</p>",
                "Contract body " + suffix,
                Map.of(OutboundEmail.MESSAGE_ID, "<" + reference + "@" + RECIPIENT_DOMAIN + ">"));
    }

    private FeedbackSamples requireFeedback() {
        Optional<FeedbackSamples> samples = feedbackSamples();
        assumeTrue(samples.isPresent(), "the provider has no feedback samples");
        assumeTrue(provider().feedback().isPresent(), "the provider has no feedback");

        return samples.get();
    }

    /**
     * Webhook samples of a provider.
     *
     * @param connection the connection the webhook belongs to (with its webhook secret, if any)
     * @param authentic a valid, authentic call
     * @param expectedTypes the event types {@code authentic} must produce, in order
     * @param unauthenticated a call with a missing or wrong authenticity proof, or {@code null}
     *     when the provider has none
     * @param malformed a call with an invalid body
     */
    public record FeedbackSamples(
            EmailConnection connection,
            FeedbackRequest authentic,
            List<FeedbackType> expectedTypes,
            FeedbackRequest unauthenticated,
            FeedbackRequest malformed) {}
}
