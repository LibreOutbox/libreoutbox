// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import static org.assertj.core.api.Assertions.assertThat;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.GreenMailUtil;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FailureKind;
import com.libreoutbox.provider.api.OutboundDestinations.DestinationRejectedException;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import jakarta.mail.internet.MimeMessage;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SmtpEmailProviderTest {
    @RegisterExtension
    static final GreenMailExtension SMTP =
            new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort())
                    .withConfiguration(
                            GreenMailConfiguration.aConfig()
                                    .withUser(SmtpTestSupport.USER, SmtpTestSupport.PASSWORD));

    private final SmtpEmailProvider provider = SmtpTestSupport.provider();

    @AfterEach
    void closeProvider() {
        provider.close();
    }

    @Test
    void given_authenticatedConnection_when_send_then_deliveredWithHeadersAndBothParts()
            throws Exception {
        // GIVEN
        EmailConnection connection = connection(SmtpTestSupport.USER, SmtpTestSupport.PASSWORD);
        OutboundEmail email =
                OutboundEmail.from(
                        connection,
                        "ref-1",
                        "ada@example.com",
                        "Grüße",
                        "<p>Hello</p>",
                        "Hello text",
                        Map.of(
                                OutboundEmail.MESSAGE_ID, "<fixed-id@example.org>",
                                OutboundEmail.LIST_UNSUBSCRIBE, "<https://example.org/u/1>"));

        // WHEN
        List<SendResult> results = provider.send(connection, List.of(email));

        // THEN
        assertThat(results).containsExactly(SendResult.accepted("<fixed-id@example.org>"));
        MimeMessage received = SMTP.getReceivedMessages()[0];
        assertThat(received.getSubject()).isEqualTo("Grüße");
        assertThat(received.getHeader("List-Unsubscribe")[0])
                .isEqualTo("<https://example.org/u/1>");
        assertThat(received.getReplyTo()[0].toString()).isEqualTo("reply@example.org");
        assertThat(GreenMailUtil.getBody(received)).contains("Hello text").contains("Hello");
    }

    @Test
    void given_emailWithoutMessageIdAndHtmlOnly_when_send_then_generatedIdIsReturned() {
        // GIVEN
        EmailConnection connection = connection(null, null);
        OutboundEmail email =
                OutboundEmail.from(
                        connection, "ref-2", "ada@example.com", "Hi", "<p>Hi</p>", null, Map.of());

        // WHEN
        List<SendResult> results = provider.send(connection, List.of(email));

        // THEN
        assertThat(results.get(0))
                .isInstanceOfSatisfying(
                        SendResult.Accepted.class,
                        accepted ->
                                assertThat(accepted.providerMessageId())
                                        .startsWith("<")
                                        .endsWith(">"));
    }

    @Test
    void given_consecutiveBatches_when_send_then_sessionsAreReused() {
        // GIVEN
        UUID id = UUID.randomUUID();
        EmailConnection connection =
                SmtpTestSupport.connection(
                        id, "127.0.0.1", SMTP.getSmtp().getPort(), SmtpSecurity.NONE, null, null);

        // WHEN
        provider.send(connection, emails(connection, 5));
        int idleAfterFirst = provider.idleSessions();
        List<SendResult> second = provider.send(connection, emails(connection, 5));

        // THEN
        assertThat(idleAfterFirst).isBetween(1, 2);
        assertThat(provider.idleSessions()).isBetween(1, 2);
        assertThat(second)
                .allSatisfy(result -> assertThat(result).isInstanceOf(SendResult.Accepted.class));
        assertThat(SMTP.getReceivedMessages()).hasSize(10);
    }

    @Test
    void given_wrongPassword_when_send_then_permanentAuthenticationFailureForTheBatch() {
        // GIVEN
        EmailConnection connection = connection(SmtpTestSupport.USER, "wrong-password");

        // WHEN
        List<SendResult> results = provider.send(connection, emails(connection, 3));

        // THEN
        assertThat(results)
                .hasSize(3)
                .allSatisfy(result ->
                        assertFailure(result, "SMTP_AUTHENTICATION_FAILED", FailureKind.PERMANENT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"STARTTLS", "TLS"})
    void given_tlsRequiredButUnsupported_when_send_then_noPlaintextFallback(String security) {
        // GIVEN
        EmailConnection connection =
                SmtpTestSupport.connection(
                        "127.0.0.1",
                        SMTP.getSmtp().getPort(),
                        SmtpSecurity.valueOf(security),
                        null,
                        null);

        // WHEN
        List<SendResult> results = provider.send(connection, emails(connection, 1));

        // THEN
        SendFailure failure = ((SendResult.Failed) results.get(0)).failure();
        assertThat(failure.code())
                .isIn("SMTP_TLS_FAILED", "SMTP_CONNECTION_FAILED", "SMTP_TIMEOUT");
        assertThat(SMTP.getReceivedMessages()).isEmpty();
    }

    @Test
    void given_serverThatNeverAnswers_when_send_then_retryableTimeout() throws Exception {
        // GIVEN
        SmtpEmailProvider impatient = SmtpTestSupport.provider(host -> {}, Duration.ofMillis(300));

        try (ServerSocket silent = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            EmailConnection connection =
                    SmtpTestSupport.connection(
                            "127.0.0.1", silent.getLocalPort(), SmtpSecurity.NONE, null, null);

            // WHEN
            List<SendResult> results = impatient.send(connection, emails(connection, 1));

            // THEN
            assertFailure(results.get(0), "SMTP_TIMEOUT", FailureKind.TEMPORARY);
        } finally {
            impatient.close();
        }
    }

    @Test
    void given_forbiddenOrUnresolvableDestination_when_send_then_batchFailsWithoutConnecting() {
        // GIVEN
        SmtpEmailProvider forbidden =
                SmtpTestSupport.provider(
                        host -> {
                            throw new DestinationRejectedException(false);
                        },
                        Duration.ofSeconds(1));
        SmtpEmailProvider unresolvable =
                SmtpTestSupport.provider(
                        host -> {
                            throw new DestinationRejectedException(true);
                        },
                        Duration.ofSeconds(1));
        EmailConnection connection = connection(null, null);

        // WHEN
        List<SendResult> denied = forbidden.send(connection, emails(connection, 2));
        List<SendResult> unknown = unresolvable.send(connection, emails(connection, 1));

        // THEN
        assertThat(denied)
                .allSatisfy(result ->
                        assertFailure(result, "SMTP_DESTINATION_FORBIDDEN", FailureKind.PERMANENT));
        assertFailure(unknown.get(0), "SMTP_CONNECTION_FAILED", FailureKind.TEMPORARY);
        assertThat(SMTP.getReceivedMessages()).isEmpty();
    }

    @Test
    void given_invalidRecipientAmongValidOnes_when_send_then_onlyThatOneIsAHardBounce() {
        // GIVEN
        EmailConnection connection = connection(null, null);
        List<OutboundEmail> emails = new ArrayList<>(emails(connection, 1));
        emails.add(
                OutboundEmail.from(
                        connection, "ref-x", "not an address", "Hi", "<p>Hi</p>", null, Map.of()));

        // WHEN
        List<SendResult> results = provider.send(connection, emails);

        // THEN
        assertThat(results.get(0)).isInstanceOf(SendResult.Accepted.class);
        assertFailure(results.get(1), "INVALID_RECIPIENT", FailureKind.RECIPIENT_REJECTED);
    }

    @Test
    void given_incompleteSettings_when_send_then_configurationInvalid() {
        // GIVEN
        EmailConnection connection =
                new EmailConnection(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "SMTP",
                        "a@example.org",
                        null,
                        null,
                        Map.of(
                                SmtpSettings.HOST,
                                "x",
                                SmtpSettings.PORT,
                                25L,
                                SmtpSettings.SECURITY,
                                "SSL"),
                        Map.of());

        // WHEN
        List<SendResult> results = provider.send(connection, emails(connection, 1));

        // THEN
        assertFailure(results.get(0), "SMTP_CONFIGURATION_INVALID", FailureKind.PERMANENT);
        assertThat(SmtpSettings.of(connection)).isEmpty();
    }

    @Test
    void given_settings_when_toString_then_passwordHidden() {
        // GIVEN
        SmtpSettings settings = new SmtpSettings("h", 25, SmtpSecurity.NONE, "u", "hunter2-pw");

        // WHEN
        String text = settings.toString();

        // THEN
        assertThat(text).contains("passwordConfigured=true").doesNotContain("hunter2");
        assertThat(provider.descriptor().setting("password").orElseThrow().secret()).isTrue();
    }

    private static EmailConnection connection(String username, String password) {
        return SmtpTestSupport.connection(
                "127.0.0.1", SMTP.getSmtp().getPort(), SmtpSecurity.NONE, username, password);
    }

    private static List<OutboundEmail> emails(EmailConnection connection, int count) {
        List<OutboundEmail> emails = new ArrayList<>();

        for (int index = 0; index < count; index++) {
            emails.add(
                    OutboundEmail.from(
                            connection,
                            "ref-" + index,
                            "user" + index + "@example.com",
                            "Subject " + index,
                            "<p>Body</p>",
                            "Body",
                            Map.of()));
        }

        return emails;
    }

    private static void assertFailure(SendResult result, String code, FailureKind kind) {
        assertThat(result)
                .isInstanceOfSatisfying(
                        SendResult.Failed.class,
                        failed -> {
                            assertThat(failed.failure().code()).isEqualTo(code);
                            assertThat(failed.failure().kind()).isEqualTo(kind);
                        });
    }
}
