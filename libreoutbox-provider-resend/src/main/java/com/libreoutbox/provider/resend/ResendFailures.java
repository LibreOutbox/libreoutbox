// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import com.libreoutbox.provider.api.FailureKind;
import com.libreoutbox.provider.api.SendFailure;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClientResponseException;

/**
 * Maps Resend API errors to normalized failures. Rate limits, quotas, 5xx responses, timeouts and
 * connection errors are temporary; rejected credentials, senders and requests are permanent.
 * Resend's error messages are never copied, because they may repeat addresses.
 */
final class ResendFailures {
    static final String AUTHENTICATION_FAILED = "RESEND_AUTHENTICATION_FAILED";
    static final String FORBIDDEN = "RESEND_FORBIDDEN";
    static final String REQUEST_REJECTED = "RESEND_REQUEST_REJECTED";
    static final String QUOTA_EXCEEDED = "RESEND_QUOTA_EXCEEDED";
    static final String RATE_LIMITED = "RESEND_RATE_LIMITED";
    static final String BUSY = "RESEND_BUSY";
    static final String UNAVAILABLE = "RESEND_UNAVAILABLE";
    static final String TIMEOUT = "RESEND_TIMEOUT";
    static final String CONFIGURATION_INVALID = "RESEND_CONFIGURATION_INVALID";

    /** Seconds until the current rate limit window ends. */
    static final String RATE_LIMIT_RESET = "ratelimit-reset";

    /** The key was already used by a request with another body. */
    private static final String IDEMPOTENCY_CONFLICT = "invalid_idempotent_request";

    /** Rate limit windows last one second. */
    private static final Duration RATE_LIMIT_WINDOW = Duration.ofSeconds(1);

    private static final Duration BUSY_DELAY = Duration.ofSeconds(5);
    private static final Pattern NAME = Pattern.compile("\"name\"\\s*:\\s*\"([a-z_]{1,64})\"");
    private static final Pattern SECONDS = Pattern.compile("\\d{1,6}");

    private ResendFailures() {}

    static SendFailure ofResponse(RestClientResponseException exception, Clock clock) {
        int status = exception.getStatusCode().value();

        return switch (status) {
            case 401 -> failure(AUTHENTICATION_FAILED, null);
            case 403 -> failure(FORBIDDEN, null);
            case 408 -> failure(TIMEOUT, null);
            case 409 -> failure(BUSY, BUSY_DELAY);
            case 429 -> limited(exception, clock);
            default -> failure(status >= 500 ? UNAVAILABLE : REQUEST_REJECTED, null);
        };
    }

    /**
     * Whether the request repeats one that Resend already accepted, with another body: a message
     * that is retried is rendered again, so its links differ.
     */
    static boolean alreadyAccepted(RestClientResponseException exception) {
        return exception.getStatusCode().value() == 409
                && IDEMPOTENCY_CONFLICT.equals(name(exception));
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

    /** Whether every other email of the connection would fail the same way right now. */
    static boolean affectsConnection(SendFailure failure) {
        return switch (failure.code()) {
            case AUTHENTICATION_FAILED, QUOTA_EXCEEDED, RATE_LIMITED -> true;
            default -> false;
        };
    }

    private static SendFailure limited(RestClientResponseException exception, Clock clock) {
        Duration requested = retryAfter(exception.getResponseHeaders());
        String name = name(exception);

        if ("daily_quota_exceeded".equals(name)) {
            return failure(QUOTA_EXCEEDED, untilNextUtcDay(clock));
        }

        if ("monthly_quota_exceeded".equals(name)) {
            return failure(QUOTA_EXCEEDED, null);
        }

        return failure(RATE_LIMITED, requested == null ? RATE_LIMIT_WINDOW : requested);
    }

    /** The daily quota resets at midnight UTC. */
    private static Duration untilNextUtcDay(Clock clock) {
        Instant now = clock.instant();
        Instant midnight =
                LocalDate.ofInstant(now, ZoneOffset.UTC)
                        .plusDays(1)
                        .atStartOfDay(ZoneOffset.UTC)
                        .toInstant();

        return Duration.between(now, midnight);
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
                ? Duration.ofSeconds(Math.max(1, Long.parseLong(value.trim())))
                : null;
    }

    private static String name(RestClientResponseException exception) {
        Matcher matcher = NAME.matcher(exception.getResponseBodyAsString());

        return matcher.find() ? matcher.group(1) : null;
    }

    private static FailureKind kind(String code) {
        return switch (code) {
            case QUOTA_EXCEEDED, RATE_LIMITED, BUSY, UNAVAILABLE, TIMEOUT -> FailureKind.TEMPORARY;
            default -> FailureKind.PERMANENT;
        };
    }

    private static String message(String code) {
        return switch (code) {
            case AUTHENTICATION_FAILED -> "Resend rejected the API key.";
            case FORBIDDEN ->
                    "Resend refused the request. Check that the sender's domain is verified and"
                            + " the API key may use it.";
            case QUOTA_EXCEEDED -> "The Resend account's email quota is used up.";
            case RATE_LIMITED -> "Resend's rate limit was reached.";
            case BUSY -> "Resend is still processing the same request.";
            case UNAVAILABLE -> "The Resend API could not be reached.";
            case TIMEOUT -> "The Resend API did not respond in time.";
            case CONFIGURATION_INVALID -> "The Resend connection has no API key.";
            default -> "Resend rejected the email.";
        };
    }
}
