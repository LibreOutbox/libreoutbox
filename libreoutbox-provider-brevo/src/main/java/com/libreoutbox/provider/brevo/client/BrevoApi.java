// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo.client;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

/** The part of the Brevo API v3 that LibreOutbox uses (declarative HTTP interface). */
@HttpExchange(accept = MediaType.APPLICATION_JSON_VALUE)
public interface BrevoApi {
    /** Header carrying the account's API key. */
    String API_KEY = "api-key";

    /**
     * Header that makes Brevo validate a request without sending it ({@code drop}), for test
     * connections.
     */
    String SANDBOX = "X-Sib-Sandbox";

    /** {@code POST /smtp/email}: sends one transactional email; answers 201 with its message id. */
    @PostExchange(url = "/smtp/email", contentType = MediaType.APPLICATION_JSON_VALUE)
    BrevoSendResponse sendTransactionalEmail(
            @RequestHeader(API_KEY) String apiKey,
            @RequestHeader(name = SANDBOX, required = false) String sandbox,
            @RequestBody BrevoSendRequest request);
}
