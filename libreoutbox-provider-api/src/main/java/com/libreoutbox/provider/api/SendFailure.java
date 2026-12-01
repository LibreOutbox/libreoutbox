// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.time.Duration;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Why a submission failed. The code is stable and the message safe to show: neither ever contains
 * provider replies, credentials, addresses or email content.
 *
 * @param code a stable code such as {@code SMTP_AUTHENTICATION_FAILED} (upper case, at most 100)
 * @param kind whether and how LibreOutbox retries
 * @param message a safe, human-readable explanation
 * @param retryAfter the earliest retry the provider asked for (for example {@code Retry-After}), or
 *     {@code null}
 */
public record SendFailure(String code, FailureKind kind, String message, Duration retryAfter) {
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,99}");

    public SendFailure {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(message, "message");

        if (!CODE.matcher(code).matches()) {
            throw new IllegalArgumentException("Invalid failure code: " + code);
        }
    }

    public static SendFailure temporary(String code, String message) {
        return new SendFailure(code, FailureKind.TEMPORARY, message, null);
    }

    public static SendFailure permanent(String code, String message) {
        return new SendFailure(code, FailureKind.PERMANENT, message, null);
    }

    public static SendFailure recipientRejected(String code, String message) {
        return new SendFailure(code, FailureKind.RECIPIENT_REJECTED, message, null);
    }

    public boolean retryable() {
        return kind == FailureKind.TEMPORARY;
    }
}
