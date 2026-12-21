// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import java.util.List;

/**
 * A message could not be accepted. Callers of {@code MessageService.enqueue} branch on {@link
 * #reason()}; the REST API answers with the public {@link #code()}.
 *
 * <p>Nothing has been written when it is thrown, and it never marks the caller's transaction
 * rollback-only, so a caller that catches it can continue and commit its own transaction. Rendering
 * happens when the message is sent, so rendering failures end the message as {@code FAILED} ({@code
 * RENDER_FAILED}) instead of rejecting it; {@code RENDER_FAILED} is no longer thrown and {@code
 * CONTENT_TOO_LARGE} means the render data exceeds its limit.
 */
public class MessageRejectedException extends ApiException {
    private static final long serialVersionUID = 1L;

    /** Why the message was rejected. */
    public enum Reason {
        /** The template does not exist, is not published, or the pinned revision is gone. */
        TEMPLATE_UNAVAILABLE(ErrorCode.PRECONDITION_FAILED),
        /** The provider does not exist or is disabled, or there is no default provider. */
        PROVIDER_UNAVAILABLE(ErrorCode.PRECONDITION_FAILED),
        /** The contact does not exist in the workspace. */
        CONTACT_NOT_FOUND(ErrorCode.NOT_FOUND),
        /** Rendering failed (for example a rendering limit was exceeded). */
        RENDER_FAILED(ErrorCode.VALIDATION_FAILED),
        /** The rendered email exceeds the storable size. */
        CONTENT_TOO_LARGE(ErrorCode.VALIDATION_FAILED),
        /** The workspace's email allowance is exhausted. */
        USAGE_LIMIT_REACHED(ErrorCode.USAGE_LIMIT_REACHED),
        /** The deadline ({@code expiresAt}) of a new message is not in the future. */
        EXPIRED(ErrorCode.VALIDATION_FAILED),
        /** The idempotency key was used before with a different request. */
        IDEMPOTENCY_CONFLICT(ErrorCode.CONFLICT);

        private final ErrorCode code;

        Reason(ErrorCode code) {
            this.code = code;
        }

        public ErrorCode code() {
            return code;
        }
    }

    private final Reason reason;

    public MessageRejectedException(Reason reason, String message) {
        this(reason, message, List.of());
    }

    public MessageRejectedException(
            Reason reason, String message, List<FieldErrorResponse> fieldErrors) {
        super(reason.code(), message, fieldErrors);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
