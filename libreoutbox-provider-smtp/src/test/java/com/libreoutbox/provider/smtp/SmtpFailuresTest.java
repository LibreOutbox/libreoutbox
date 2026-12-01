// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.provider.api.FailureKind;
import com.libreoutbox.provider.api.SendFailure;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.InternetAddress;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.stream.Stream;
import javax.net.ssl.SSLHandshakeException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class SmtpFailuresTest {

    static Stream<Arguments> failures() throws Exception {
        InternetAddress[] invalid = {new InternetAddress("nobody@example.com")};

        return Stream.of(
                Arguments.of(
                        new AuthenticationFailedException("535 5.7.8 failed"),
                        "SMTP_AUTHENTICATION_FAILED",
                        FailureKind.PERMANENT),
                Arguments.of(
                        new SendFailedException(
                                "550 5.1.1 User unknown", null, null, null, invalid),
                        "SMTP_RECIPIENT_REJECTED",
                        FailureKind.RECIPIENT_REJECTED),
                Arguments.of(
                        new SendFailedException("451 4.3.0 Try later", null, null, null, invalid),
                        "SMTP_TEMPORARY_REJECTION",
                        FailureKind.TEMPORARY),
                Arguments.of(
                        new SendFailedException("554 5.7.1 Message rejected"),
                        "SMTP_REJECTED",
                        FailureKind.PERMANENT),
                Arguments.of(
                        new SendFailedException("Invalid Addresses"),
                        "SMTP_REJECTED",
                        FailureKind.PERMANENT),
                Arguments.of(
                        wrapped(new SocketTimeoutException("Read timed out")),
                        "SMTP_TIMEOUT",
                        FailureKind.TEMPORARY),
                Arguments.of(
                        wrapped(new ConnectException("Connection refused")),
                        "SMTP_CONNECTION_FAILED",
                        FailureKind.TEMPORARY),
                Arguments.of(
                        wrapped(new UnknownHostException("smtp.invalid")),
                        "SMTP_CONNECTION_FAILED",
                        FailureKind.TEMPORARY),
                Arguments.of(
                        wrapped(new SSLHandshakeException("PKIX path building failed")),
                        "SMTP_TLS_FAILED",
                        FailureKind.PERMANENT),
                Arguments.of(
                        chained(
                                new MessagingException(
                                        "STARTTLS is required but host does not support STARTTLS")),
                        "SMTP_TLS_FAILED",
                        FailureKind.PERMANENT),
                Arguments.of(
                        new MessagingException("Something odd"),
                        "SMTP_SEND_FAILED",
                        FailureKind.TEMPORARY));
    }

    @ParameterizedTest
    @MethodSource("failures")
    void given_smtpFailure_when_classify_then_codeAndKindMatch(
            Exception exception, String code, FailureKind kind) {
        // WHEN
        SendFailure failure = SmtpFailures.classify(exception);

        // THEN
        assertThat(failure.code()).isEqualTo(code);
        assertThat(failure.kind()).isEqualTo(kind);
        assertThat(failure.message()).doesNotContain("nobody@", "5.1.1", "PKIX");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "SMTP_DESTINATION_FORBIDDEN",
                "SMTP_CONFIGURATION_INVALID",
                "INVALID_MESSAGE",
                "UNKNOWN_CODE"
            })
    void given_code_when_failure_then_safeMessage(String code) {
        // WHEN
        SendFailure failure = SmtpFailures.failure(code);

        // THEN
        assertThat(failure.message()).isNotBlank().endsWith(".");
        assertThat(failure.kind()).isEqualTo(FailureKind.PERMANENT);
    }

    private static MessagingException wrapped(Exception cause) {
        return new MessagingException("Couldn't connect", cause);
    }

    private static MessagingException chained(MessagingException next) {
        MessagingException outer = new MessagingException("Outer");
        outer.setNextException(next);

        return outer;
    }
}
