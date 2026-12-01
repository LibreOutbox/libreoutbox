// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.error;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import java.util.List;

/**
 * A failure that maps to a public error response. The message must be safe to show to API clients:
 * it never contains secrets, internal identifiers of other workspaces or stack details.
 */
public class ApiException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final ErrorCode code;
    private final transient List<FieldErrorResponse> fieldErrors;

    public ApiException(ErrorCode code, String message) {
        this(code, message, List.of());
    }

    public ApiException(ErrorCode code, String message, List<FieldErrorResponse> fieldErrors) {
        super(message);
        this.code = code;
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    public static ApiException notFound(String resource) {
        return new ApiException(ErrorCode.NOT_FOUND, resource + " was not found.");
    }

    public static ApiException conflict(String message) {
        return new ApiException(ErrorCode.CONFLICT, message);
    }

    public static ApiException invalid(String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, message);
    }

    public static ApiException invalidField(String field, String fieldCode, String message) {
        return new ApiException(
                ErrorCode.VALIDATION_FAILED,
                ErrorCode.VALIDATION_FAILED.defaultMessage(),
                List.of(new FieldErrorResponse(field, fieldCode, message)));
    }

    public static ApiException forbidden(String message) {
        return new ApiException(ErrorCode.FORBIDDEN, message);
    }

    public static ApiException precondition(String message) {
        return new ApiException(ErrorCode.PRECONDITION_FAILED, message);
    }

    public ErrorCode code() {
        return code;
    }

    public List<FieldErrorResponse> fieldErrors() {
        return fieldErrors;
    }
}
