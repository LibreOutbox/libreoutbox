// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

/** A webhook call that is not authentic or cannot be parsed. */
public class FeedbackRejectedException extends Exception {
    private static final long serialVersionUID = 1L;

    /** Why the call was rejected. */
    public enum Reason {
        /** The provider's authenticity proof is missing or wrong. */
        UNAUTHENTICATED,
        /** Verification could not complete, so the provider should retry. */
        UNAVAILABLE,
        /** The body is not a valid webhook payload. */
        MALFORMED
    }

    private final Reason reason;

    public FeedbackRejectedException(Reason reason) {
        this(reason, null);
    }

    public FeedbackRejectedException(Reason reason, Throwable cause) {
        super(reason.name(), cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
