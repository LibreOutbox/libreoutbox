// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend.client;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/** One email: the body of {@code POST /emails} and an element of {@code POST /emails/batch}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ResendSendRequest(
        String from,
        List<String> to,
        @JsonProperty("reply_to") String replyTo,
        String subject,
        String html,
        String text,
        Map<String, String> headers,
        List<ResendTag> tags) {
    /** Never includes addresses or content. */
    @Override
    public String toString() {
        return "ResendSendRequest[headers=" + (headers == null ? "[]" : headers.keySet()) + "]";
    }
}
