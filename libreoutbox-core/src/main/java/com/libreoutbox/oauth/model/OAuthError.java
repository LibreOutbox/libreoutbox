// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

import org.springframework.http.HttpStatus;

/**
 * OAuth error codes (RFC 6749 section 5.2, RFC 7591 section 3.2.2, RFC 8707 section 2). The
 * protocol endpoints answer with these codes instead of LibreOutbox's error shape because OAuth
 * clients parse them.
 */
public enum OAuthError {
    INVALID_REQUEST("invalid_request", HttpStatus.BAD_REQUEST),
    INVALID_CLIENT("invalid_client", HttpStatus.UNAUTHORIZED),
    INVALID_GRANT("invalid_grant", HttpStatus.BAD_REQUEST),
    UNAUTHORIZED_CLIENT("unauthorized_client", HttpStatus.BAD_REQUEST),
    UNSUPPORTED_GRANT_TYPE("unsupported_grant_type", HttpStatus.BAD_REQUEST),
    UNSUPPORTED_RESPONSE_TYPE("unsupported_response_type", HttpStatus.BAD_REQUEST),
    INVALID_SCOPE("invalid_scope", HttpStatus.BAD_REQUEST),
    INVALID_TARGET("invalid_target", HttpStatus.BAD_REQUEST),
    ACCESS_DENIED("access_denied", HttpStatus.FORBIDDEN),
    INVALID_REDIRECT_URI("invalid_redirect_uri", HttpStatus.BAD_REQUEST),
    INVALID_CLIENT_METADATA("invalid_client_metadata", HttpStatus.BAD_REQUEST),
    TEMPORARILY_UNAVAILABLE("temporarily_unavailable", HttpStatus.TOO_MANY_REQUESTS),
    SERVER_ERROR("server_error", HttpStatus.INTERNAL_SERVER_ERROR);

    private final String code;
    private final HttpStatus status;

    OAuthError(String code, HttpStatus status) {
        this.code = code;
        this.status = status;
    }

    public String code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }
}
