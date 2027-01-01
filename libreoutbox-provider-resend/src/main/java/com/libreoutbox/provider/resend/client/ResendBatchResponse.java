// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * Response of {@code POST /emails/batch}.
 *
 * @param data the accepted emails, in request order
 * @param errors the emails that failed validation (permissive validation only)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ResendBatchResponse(List<ResendSendResponse> data, List<InvalidEmail> errors) {
    public ResendBatchResponse {
        data = data == null ? List.of() : data;
        errors = errors == null ? List.of() : errors;
    }

    /** An invalid email by its index in the request. Resend's message may repeat an address. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record InvalidEmail(int index) {}
}
