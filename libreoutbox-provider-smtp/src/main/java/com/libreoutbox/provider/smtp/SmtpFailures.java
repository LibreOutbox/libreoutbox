// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import com.libreoutbox.provider.api.FailureKind;
import com.libreoutbox.provider.api.SendFailure;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.cert.CertificateException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLException;

/**
 * Classifies SMTP failures into stable codes and retryability. SMTP 4xx replies, timeouts and
 * connection failures are temporary; 5xx replies, authentication and TLS failures are permanent,
 * and a 5xx rejection of the recipient is a hard bounce. The exception graph (causes and chained
 * exceptions) is searched breadth first so the most specific reason wins over generic wrappers.
 * Messages never repeat the server's reply, which may contain addresses.
 */
public final class SmtpFailures {
    public static final String AUTHENTICATION_FAILED = "SMTP_AUTHENTICATION_FAILED";
    public static final String RECIPIENT_REJECTED = "SMTP_RECIPIENT_REJECTED";
    public static final String TEMPORARY_REJECTION = "SMTP_TEMPORARY_REJECTION";
    public static final String REJECTED = "SMTP_REJECTED";
    public static final String CONNECTION_FAILED = "SMTP_CONNECTION_FAILED";
    public static final String TIMEOUT = "SMTP_TIMEOUT";
    public static final String TLS_FAILED = "SMTP_TLS_FAILED";
    public static final String DESTINATION_FORBIDDEN = "SMTP_DESTINATION_FORBIDDEN";
    public static final String CONFIGURATION_INVALID = "SMTP_CONFIGURATION_INVALID";
    public static final String SEND_FAILED = "SMTP_SEND_FAILED";
    public static final String INVALID_RECIPIENT = "INVALID_RECIPIENT";
    public static final String INVALID_MESSAGE = "INVALID_MESSAGE";

    private static final int PERMANENT_REPLY = 500;
    private static final Pattern REPLY_CODE = Pattern.compile("^([45][0-9]{2})[ -]");

    private SmtpFailures() {}

    /** The failure with the code's safe message. */
    public static SendFailure failure(String code) {
        return new SendFailure(code, kind(code), message(code), null);
    }

    public static SendFailure classify(Exception exception) {
        Queue<Throwable> pending = new ArrayDeque<>();
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        pending.add(exception);
        String fallback = null;

        while (!pending.isEmpty()) {
            Throwable current = pending.remove();

            if (!visited.add(current)) {
                continue;
            }

            String specific = specific(current);

            if (specific != null) {
                return failure(specific);
            }

            if (fallback == null) {
                fallback = generic(current);
            }

            enqueueRelated(current, pending);
        }

        return failure(fallback != null ? fallback : SEND_FAILED);
    }

    private static String specific(Throwable current) {
        if (current instanceof AuthenticationFailedException) {
            return AUTHENTICATION_FAILED;
        }

        int replyCode = replyCode(current);

        if (replyCode > 0) {
            boolean recipient =
                    current instanceof SendFailedException failed
                            && failed.getInvalidAddresses() != null
                            && failed.getInvalidAddresses().length > 0;

            if (replyCode < PERMANENT_REPLY) {
                return TEMPORARY_REJECTION;
            }

            return recipient ? RECIPIENT_REJECTED : REJECTED;
        }

        if (current instanceof SSLException || current instanceof CertificateException) {
            return TLS_FAILED;
        }

        if (current instanceof SocketTimeoutException) {
            return TIMEOUT;
        }

        if (current instanceof SocketException || current instanceof UnknownHostException) {
            return CONNECTION_FAILED;
        }

        return null;
    }

    /** Reasons recognisable only from generic exception types or library messages. */
    private static String generic(Throwable current) {
        String message = current.getMessage() == null ? "" : current.getMessage();

        // Jakarta Mail reports a server without STARTTLS support only through the message text.
        if (current instanceof MessagingException
                && message.toUpperCase(Locale.ROOT).contains("STARTTLS")) {
            return TLS_FAILED;
        }

        if (current instanceof SendFailedException) {
            return REJECTED;
        }

        return null;
    }

    /** The SMTP reply code of a mail exception, or 0 when it carries none. */
    static int replyCode(Throwable current) {
        if (!(current instanceof MessagingException) || current.getMessage() == null) {
            return 0;
        }

        Matcher matcher = REPLY_CODE.matcher(current.getMessage());

        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    private static void enqueueRelated(Throwable current, Queue<Throwable> pending) {
        if (current instanceof MessagingException mail && mail.getNextException() != null) {
            pending.add(mail.getNextException());
        }

        if (current.getCause() != null) {
            pending.add(current.getCause());
        }
    }

    private static FailureKind kind(String code) {
        return switch (code) {
            case RECIPIENT_REJECTED, INVALID_RECIPIENT -> FailureKind.RECIPIENT_REJECTED;
            case TEMPORARY_REJECTION, CONNECTION_FAILED, TIMEOUT, SEND_FAILED ->
                    FailureKind.TEMPORARY;
            default -> FailureKind.PERMANENT;
        };
    }

    /** A human-readable explanation that reveals nothing about the server's reply. */
    static String message(String code) {
        return switch (code) {
            case AUTHENTICATION_FAILED -> "The SMTP server rejected the credentials.";
            case RECIPIENT_REJECTED -> "The SMTP server rejected the recipient.";
            case TEMPORARY_REJECTION -> "The SMTP server temporarily refused the email.";
            case REJECTED -> "The SMTP server refused the email.";
            case CONNECTION_FAILED -> "The SMTP server could not be reached.";
            case TIMEOUT -> "The SMTP server did not respond in time.";
            case TLS_FAILED -> "A secure connection to the SMTP server could not be established.";
            case DESTINATION_FORBIDDEN ->
                    "The SMTP host points to a private or reserved network address.";
            case CONFIGURATION_INVALID -> "The SMTP settings are incomplete.";
            case INVALID_RECIPIENT -> "The recipient address is invalid.";
            case INVALID_MESSAGE -> "The email could not be built.";
            default -> "The email could not be sent.";
        };
    }
}
