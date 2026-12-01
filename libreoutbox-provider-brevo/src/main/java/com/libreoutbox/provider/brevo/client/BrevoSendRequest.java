// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo.client;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

/**
 * Body of {@code POST /smtp/email}. Brevo's {@code messageVersions} batching is deliberately not
 * used: versions cannot carry per-recipient headers, and every LibreOutbox email has its own
 * correlation and unsubscribe headers.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BrevoSendRequest(
        BrevoAddress sender,
        List<BrevoAddress> to,
        BrevoAddress replyTo,
        String subject,
        String htmlContent,
        String textContent,
        Map<String, String> headers) {
    /** Never includes addresses or content. */
    @Override
    public String toString() {
        return "BrevoSendRequest[headers=" + (headers == null ? "[]" : headers.keySet()) + "]";
    }
}
