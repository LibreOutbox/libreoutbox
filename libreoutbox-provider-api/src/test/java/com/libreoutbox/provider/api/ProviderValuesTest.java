// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProviderValuesTest {

    @Test
    void given_differentCallbacks_when_equals_then_onlyDataMatters() {
        // GIVEN
        var first =
                new ProviderDescriptor(
                        "TEST",
                        "Test",
                        List.of(),
                        1,
                        true,
                        true,
                        false,
                        false,
                        settings -> List.of());
        var second = new ProviderDescriptor("TEST", "Test", List.of(), 1, true, true, false);
        var email =
                new OutboundEmail(
                        "ref",
                        "from",
                        null,
                        null,
                        "to",
                        "subject",
                        "html",
                        null,
                        Map.of(),
                        false,
                        false,
                        url -> true);
        var copy =
                new OutboundEmail(
                        "ref", "from", null, null, "to", "subject", "html", null, Map.of());

        // WHEN
        boolean sameProvider = first.equals(second);
        boolean sameEmail = email.equals(copy);

        // THEN
        assertThat(sameProvider).isTrue();
        assertThat(sameEmail).isTrue();
        assertThat(first).hasSameHashCodeAs(second);
        assertThat(email).hasSameHashCodeAs(copy);
        assertThat(first.toString()).isEqualTo(second.toString());
        assertThat(email.toString()).isEqualTo(copy.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"smtp", "1SMTP", "", "A_VERY_LONG_PROVIDER_TYPE"})
    void given_invalidType_when_constructingDescriptor_then_rejected(String type) {
        // WHEN
        Throwable failure =
                catchThrowable(
                        () -> new ProviderDescriptor(type, "X", List.of(), 1, false, false, false));

        // THEN
        assertThat(failure).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void given_duplicateSettingsOrBadBatchSize_when_constructingDescriptor_then_rejected() {
        // GIVEN
        SettingField field = SettingField.builder("host", "Host", SettingType.STRING).build();

        // WHEN
        Throwable duplicate =
                catchThrowable(() ->
                        new ProviderDescriptor(
                                "X", "X", List.of(field, field), 1, false, false, false));
        Throwable batch =
                catchThrowable(
                        () -> new ProviderDescriptor("X", "X", List.of(), 0, false, false, false));

        // THEN
        assertThat(duplicate).isInstanceOf(IllegalArgumentException.class);
        assertThat(batch).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void given_invalidSettingFields_when_building_then_rejected() {
        // WHEN
        Throwable name =
                catchThrowable(
                        () -> SettingField.builder("Bad-Name", "X", SettingType.STRING).build());
        Throwable secret =
                catchThrowable(() ->
                        SettingField.builder("port", "X", SettingType.INTEGER).secret().build());
        Throwable enumeration =
                catchThrowable(() -> SettingField.builder("mode", "X", SettingType.ENUM).build());

        // THEN
        assertThat(name).isInstanceOf(IllegalArgumentException.class);
        assertThat(secret).isInstanceOf(IllegalArgumentException.class);
        assertThat(enumeration).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void given_connection_when_readingAndPrinting_then_typedValuesAndNoSecrets() {
        // GIVEN
        EmailConnection connection =
                new EmailConnection(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "SMTP",
                        "a@example.com",
                        null,
                        null,
                        Map.of("host", "smtp.example.com", "port", 587L, "tls", true),
                        Map.of("password", "hunter2-secret"));

        // WHEN
        String text = connection.toString();

        // THEN
        assertThat(text).contains("password").doesNotContain("hunter2");
        assertThat(connection.text("host")).isEqualTo("smtp.example.com");
        assertThat(connection.text("port")).isNull();
        assertThat(connection.number("port", 25)).isEqualTo(587);
        assertThat(connection.number("missing", 25)).isEqualTo(25);
        assertThat(connection.flag("tls")).isTrue();
        assertThat(connection.secret("password")).isEqualTo("hunter2-secret");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Hi\r\nBcc: victim@example.com", "Hi\nthere", "Hi\r"})
    void given_subjectWithLineBreak_when_constructingEmail_then_rejected(String subject) {
        // WHEN
        Throwable failure = catchThrowable(() -> email(subject, Map.of()));

        // THEN
        assertThat(failure).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void given_badHeaders_when_constructingEmail_then_rejected() {
        // WHEN
        Throwable value =
                catchThrowable(() -> email("Hi", Map.of("X-Test", "a\r\nBcc: x@example.com")));
        Throwable name = catchThrowable(() -> email("Hi", Map.of("Bad:Name", "x")));

        // THEN
        assertThat(value).isInstanceOf(IllegalArgumentException.class);
        assertThat(name).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void given_email_when_toString_then_contentAndAddressesAreOmitted() {
        // GIVEN
        OutboundEmail email = email("Secret subject", Map.of(OutboundEmail.MESSAGE_ID, "<id@x>"));

        // WHEN
        String text = email.toString();

        // THEN
        assertThat(text).contains("example.com", "ref-1").doesNotContain("Secret", "ada@", "<p>");
        assertThat(email.messageId()).isEqualTo("<id@x>");
        assertThat(OutboundEmail.domainOf("nodomain")).isEqualTo("?");
        assertThat(OutboundEmail.domainOf(null)).isEqualTo("?");
    }

    @Test
    void given_resultsAndFailures_when_constructing_then_validated() {
        // WHEN
        Throwable blankId = catchThrowable(() -> SendResult.accepted(" "));
        Throwable badCode = catchThrowable(() -> SendFailure.temporary("bad code", "x"));
        SendResult failed = SendResult.failed(SendFailure.recipientRejected("REJECTED", "No"));

        // THEN
        assertThat(blankId).isInstanceOf(IllegalArgumentException.class);
        assertThat(badCode).isInstanceOf(IllegalArgumentException.class);
        assertThat(((SendResult.Failed) failed).failure().retryable()).isFalse();
        assertThat(SendFailure.temporary("SLOW", "x").retryable()).isTrue();
        assertThat(SendFailure.permanent("NO", "x").kind()).isEqualTo(FailureKind.PERMANENT);
        assertThat(new ProviderException(SendFailure.permanent("NO", "Nope")).getMessage())
                .isEqualTo("Nope");
    }

    @Test
    void given_bounceTypeMismatch_when_constructingEvent_then_rejected() {
        // WHEN
        Throwable missing =
                catchThrowable(() ->
                        new FeedbackEvent(
                                "e1",
                                FeedbackType.BOUNCED,
                                null,
                                null,
                                null,
                                null,
                                null,
                                false,
                                "x"));
        Throwable extra =
                catchThrowable(() ->
                        new FeedbackEvent(
                                "e1",
                                FeedbackType.OPENED,
                                BounceType.SOFT,
                                null,
                                null,
                                null,
                                null,
                                false,
                                "x"));
        Throwable longId =
                catchThrowable(() ->
                        new FeedbackEvent(
                                "x".repeat(129),
                                FeedbackType.OPENED,
                                null,
                                null,
                                null,
                                null,
                                null,
                                false,
                                "x"));
        FeedbackEvent valid =
                new FeedbackEvent(
                        "e1",
                        FeedbackType.BOUNCED,
                        BounceType.HARD,
                        "p",
                        "r",
                        Instant.EPOCH,
                        null,
                        false,
                        "x");

        // THEN
        assertThat(missing).isInstanceOf(IllegalArgumentException.class);
        assertThat(extra).isInstanceOf(IllegalArgumentException.class);
        assertThat(longId).isInstanceOf(IllegalArgumentException.class);
        assertThat(valid.bounceType()).isEqualTo(BounceType.HARD);
    }

    @Test
    void given_destinationRejection_when_constructing_then_reasonKept() {
        // WHEN
        var unresolvable = new OutboundDestinations.DestinationRejectedException(true);
        var forbidden = new OutboundDestinations.DestinationRejectedException(false);

        // THEN
        assertThat(unresolvable.unresolvable()).isTrue();
        assertThat(forbidden.unresolvable()).isFalse();
    }

    private static OutboundEmail email(String subject, Map<String, String> headers) {
        return new OutboundEmail(
                "ref-1",
                "hello@example.org",
                "Example",
                null,
                "ada@example.com",
                subject,
                "<p>Hi</p>",
                null,
                headers);
    }
}
