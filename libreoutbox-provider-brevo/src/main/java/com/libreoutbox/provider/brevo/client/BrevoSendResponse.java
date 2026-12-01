// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** Response of {@code POST /smtp/email}: the message id (or ids, for message versions). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BrevoSendResponse(String messageId, List<String> messageIds) {
    /** The single message id, or {@code null}. */
    public String firstMessageId() {
        if (messageId != null && !messageId.isBlank()) {
            return messageId;
        }

        return messageIds == null || messageIds.isEmpty() ? null : messageIds.get(0);
    }
}
