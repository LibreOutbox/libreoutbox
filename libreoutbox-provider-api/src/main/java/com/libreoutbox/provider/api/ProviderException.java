// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

/**
 * A failed submission inside a provider implementation, carrying its normalized {@link
 * SendFailure}. The cause is kept for operators and must only be logged at debug level, because
 * provider replies may contain addresses.
 */
public class ProviderException extends Exception {
    private static final long serialVersionUID = 1L;

    private final transient SendFailure failure;

    public ProviderException(SendFailure failure) {
        this(failure, null);
    }

    public ProviderException(SendFailure failure, Throwable cause) {
        super(failure.message(), cause);
        this.failure = failure;
    }

    public SendFailure failure() {
        return failure;
    }
}
