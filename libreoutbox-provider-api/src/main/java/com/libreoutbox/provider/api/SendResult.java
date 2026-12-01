// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.util.Objects;

/** The normalized outcome of submitting one email. */
public sealed interface SendResult {
    static SendResult accepted(String providerMessageId) {
        return new Accepted(providerMessageId);
    }

    static SendResult failed(SendFailure failure) {
        return new Failed(failure);
    }

    /**
     * The provider accepted the email for delivery.
     *
     * @param providerMessageId the provider's identifier of the email, used to correlate its
     *     feedback (the {@code Message-ID} header for SMTP); at most 1000 characters
     */
    record Accepted(String providerMessageId) implements SendResult {
        public Accepted {
            Objects.requireNonNull(providerMessageId, "providerMessageId");

            if (providerMessageId.isBlank() || providerMessageId.length() > 1000) {
                throw new IllegalArgumentException("Invalid provider message id");
            }
        }
    }

    /** The provider did not accept the email. */
    record Failed(SendFailure failure) implements SendResult {
        public Failed {
            Objects.requireNonNull(failure, "failure");
        }
    }
}
