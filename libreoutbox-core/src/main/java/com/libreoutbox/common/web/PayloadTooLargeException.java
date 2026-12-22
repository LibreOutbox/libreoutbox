// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import java.io.IOException;

/** A request body without a declared length turned out larger than the configured limit. */
public class PayloadTooLargeException extends IOException {
    private static final long serialVersionUID = 1L;

    public PayloadTooLargeException(long maxBytes) {
        super("The request body exceeds " + maxBytes + " bytes");
    }

    /** Whether reading an oversized body caused the failure, however readers wrapped it. */
    public static boolean causedBy(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof PayloadTooLargeException) {
                return true;
            }
        }

        return false;
    }
}
