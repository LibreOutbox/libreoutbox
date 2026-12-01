// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.model;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackHandler;

/**
 * The provider a feedback webhook belongs to, with its type's feedback handler. Never log it: the
 * provider carries decrypted secrets.
 */
public record FeedbackTarget(EmailConnection provider, FeedbackHandler handler) {
    @Override
    public String toString() {
        return "FeedbackTarget[provider=" + provider.id() + "]";
    }
}
