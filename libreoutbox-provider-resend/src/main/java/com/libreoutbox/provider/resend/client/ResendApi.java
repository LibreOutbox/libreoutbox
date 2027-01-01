// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend.client;

import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

/** The part of the Resend API that LibreOutbox uses (declarative HTTP interface). */
@HttpExchange(accept = MediaType.APPLICATION_JSON_VALUE)
public interface ResendApi {
    /** Resend answers a repeated request with the same key and body without sending it again. */
    String IDEMPOTENCY_KEY = "Idempotency-Key";

    /** How a batch with invalid emails is handled: see {@link #PERMISSIVE}. */
    String BATCH_VALIDATION = "x-batch-validation";

    /** Sends the valid emails of a batch and reports the invalid ones by index. */
    String PERMISSIVE = "permissive";

    /** {@code POST /emails}: sends one email. */
    @PostExchange(url = "/emails", contentType = MediaType.APPLICATION_JSON_VALUE)
    ResendSendResponse sendEmail(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
            @RequestBody ResendSendRequest request);

    /** {@code POST /emails/batch}: sends up to 100 emails, each with its own headers and tags. */
    @PostExchange(url = "/emails/batch", contentType = MediaType.APPLICATION_JSON_VALUE)
    ResendBatchResponse sendBatch(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
            @RequestHeader(BATCH_VALIDATION) String validation,
            @RequestBody List<ResendSendRequest> requests);
}
