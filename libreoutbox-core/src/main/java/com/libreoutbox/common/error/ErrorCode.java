// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.error;

import org.springframework.http.HttpStatus;

/** Stable public error codes. Clients branch on the code; messages may change between versions. */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "The request is invalid."),
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "The request is malformed."),
    WORKSPACE_REQUIRED(
            HttpStatus.BAD_REQUEST, "Select a workspace with the X-Workspace-Id header."),
    WORKSPACE_NOT_ALLOWED(
            HttpStatus.FORBIDDEN,
            "This connection may not use that workspace. Call list_workspaces for the workspaces"
                    + " it may use."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Authentication is required."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "You do not have permission to perform this action."),
    CSRF_TOKEN_INVALID(
            HttpStatus.FORBIDDEN,
            "The CSRF token is missing or invalid. Browser sessions send the XSRF-TOKEN cookie"
                    + " value in the X-XSRF-TOKEN header; API clients authenticate with"
                    + " Authorization: Bearer <API key> instead."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "The resource was not found."),
    METHOD_NOT_ALLOWED(
            HttpStatus.METHOD_NOT_ALLOWED, "The HTTP method is not allowed for this resource."),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "The requested media type is not available."),
    CONFLICT(HttpStatus.CONFLICT, "The request conflicts with the current state of the resource."),
    PRECONDITION_FAILED(
            HttpStatus.PRECONDITION_FAILED, "A precondition of the request is not met."),
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "The request is too large."),
    UNSUPPORTED_MEDIA_TYPE(
            HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Use Content-Type: application/json."),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Try again later."),
    SETUP_REQUIRED(HttpStatus.CONFLICT, "The installation has not been set up yet."),
    SETUP_COMPLETED(HttpStatus.GONE, "The installation has already been set up."),
    MESSAGE_CONTENT_EXPIRED(
            HttpStatus.GONE,
            "The message content is no longer available (retention, erasure or a deleted"
                    + " template)."),
    USAGE_LIMIT_REACHED(
            HttpStatus.PAYMENT_REQUIRED, "The usage limit of the workspace is reached."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred."),
    SERVICE_UNAVAILABLE(
            HttpStatus.SERVICE_UNAVAILABLE,
            "The service is temporarily unavailable. Try again later.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }

    /**
     * The generic code of an HTTP status, for failures that carry only a status (servlet errors,
     * Spring's {@code ResponseStatusException}).
     */
    public static ErrorCode ofStatus(int status) {
        return switch (status) {
            case 400 -> BAD_REQUEST;
            case 401 -> UNAUTHENTICATED;
            case 403 -> FORBIDDEN;
            case 404, 410 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            case 406 -> NOT_ACCEPTABLE;
            case 409 -> CONFLICT;
            case 412 -> PRECONDITION_FAILED;
            case 413 -> PAYLOAD_TOO_LARGE;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 429 -> RATE_LIMITED;
            case 503 -> SERVICE_UNAVAILABLE;
            default -> status >= 500 ? INTERNAL_ERROR : BAD_REQUEST;
        };
    }
}
