// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo;

import com.libreoutbox.provider.api.FailureKind;
import com.libreoutbox.provider.api.SendFailure;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClientResponseException;

/**
 * Maps Brevo API errors to normalized failures. 429 and 5xx responses, timeouts, connection errors
 * and missing credits are temporary; rejected credentials and invalid requests are permanent.
 * Brevo's error messages are never copied, because they may repeat addresses.
 */
final class BrevoFailures {
    static final String AUTHENTICATION_FAILED = "BREVO_AUTHENTICATION_FAILED";
    static final String FORBIDDEN = "BREVO_FORBIDDEN";
    static final String REQUEST_REJECTED = "BREVO_REQUEST_REJECTED";
    static final String NOT_ENOUGH_CREDITS = "BREVO_NOT_ENOUGH_CREDITS";
    static final String RATE_LIMITED = "BREVO_RATE_LIMITED";
    static final String UNAVAILABLE = "BREVO_UNAVAILABLE";
    static final String TIMEOUT = "BREVO_TIMEOUT";
    static final String CONFIGURATION_INVALID = "BREVO_CONFIGURATION_INVALID";

    /** Brevo's rate limit headers give the seconds until the window resets. */
    static final String RATE_LIMIT_RESET = "x-sib-ratelimit-reset";

    private static final Pattern CREDITS =
            Pattern.compile("\"code\"\\s*:\\s*\"not_enough_credits\"");
    private static final Pattern SECONDS = Pattern.compile("\\d{1,6}");

    private BrevoFailures() {}

    static SendFailure ofResponse(RestClientResponseException exception) {
        int status = exception.getStatusCode().value();

        return switch (status) {
            case 401 -> failure(AUTHENTICATION_FAILED, null);
            case 403 -> failure(FORBIDDEN, null);
            case 429 -> failure(RATE_LIMITED, retryAfter(exception.getResponseHeaders()));
            default -> {
                if (status >= 500) {
                    yield failure(UNAVAILABLE, null);
                }

                boolean credits =
                        status == 400
                                && CREDITS.matcher(exception.getResponseBodyAsString()).find();

                yield failure(credits ? NOT_ENOUGH_CREDITS : REQUEST_REJECTED, null);
            }
        };
    }

    /** A network failure: a timeout or an unreachable API. */
    static SendFailure ofNetwork(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException) {
                return failure(TIMEOUT, null);
            }
        }

        return failure(UNAVAILABLE, null);
    }

    static SendFailure failure(String code, Duration retryAfter) {
        return new SendFailure(code, kind(code), message(code), retryAfter);
    }

    private static Duration retryAfter(HttpHeaders headers) {
        if (headers == null) {
            return null;
        }

        String value = headers.getFirst(HttpHeaders.RETRY_AFTER);

        if (value == null) {
            value = headers.getFirst(RATE_LIMIT_RESET);
        }

        return value != null && SECONDS.matcher(value.trim()).matches()
                ? Duration.ofSeconds(Long.parseLong(value.trim()))
                : null;
    }

    private static FailureKind kind(String code) {
        return switch (code) {
            case NOT_ENOUGH_CREDITS, RATE_LIMITED, UNAVAILABLE, TIMEOUT -> FailureKind.TEMPORARY;
            default -> FailureKind.PERMANENT;
        };
    }

    private static String message(String code) {
        return switch (code) {
            case AUTHENTICATION_FAILED -> "Brevo rejected the API key.";
            case FORBIDDEN -> "Brevo refused the request for this account or IP address.";
            case NOT_ENOUGH_CREDITS -> "The Brevo account has not enough email credits.";
            case RATE_LIMITED -> "Brevo's rate limit was reached.";
            case UNAVAILABLE -> "The Brevo API could not be reached.";
            case TIMEOUT -> "The Brevo API did not respond in time.";
            case CONFIGURATION_INVALID -> "The Brevo connection has no API key.";
            default -> "Brevo rejected the email.";
        };
    }
}
