// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.api;

import com.libreoutbox.oauth.api.dto.OAuthErrorResponse;
import com.libreoutbox.oauth.model.OAuthError;
import com.libreoutbox.oauth.model.OAuthException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

/**
 * Writes OAuth errors of the protocol endpoints in the OAuth format (RFC 6749 section 5.2), which
 * OAuth clients parse, instead of LibreOutbox's error shape. {@code invalid_client} answers 401
 * with a {@code WWW-Authenticate} header, rate limits 429 with {@code Retry-After}. Used by
 * controller-local exception handlers, which take precedence over the global advice.
 */
final class OAuthProtocolErrors {
    private OAuthProtocolErrors() {}

    static ResponseEntity<OAuthErrorResponse> response(OAuthException exception) {
        OAuthError error = exception.error();
        ResponseEntity.BodyBuilder response =
                ResponseEntity.status(error.status()).cacheControl(CacheControl.noStore());

        if (error == OAuthError.INVALID_CLIENT) {
            response.header(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"libreoutbox\"");
        }

        if (error == OAuthError.TEMPORARILY_UNAVAILABLE) {
            response.header(HttpHeaders.RETRY_AFTER, "60");
        }

        return response.body(new OAuthErrorResponse(error.code(), exception.description()));
    }
}
