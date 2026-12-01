// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import com.libreoutbox.templates.model.RendererTemplateError;
import java.time.Duration;
import java.util.List;

/**
 * A renderer call that produced no per-item results. The message is safe to log: it never contains
 * template source or render data.
 */
public class RendererException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /** What went wrong, which decides how the caller reacts. */
    public enum Kind {
        /** No replica answered usefully (down, busy, timed out, circuit open): try again later. */
        UNAVAILABLE,
        /** The batch exceeded the renderer's time, memory or size limits: split it. */
        BATCH_FAILED,
        /** The template does not pass the renderer's current rules. */
        TEMPLATE_INVALID,
        /** The renderer refused the request (wrong token, request outside its schema). */
        REJECTED
    }

    private final Kind kind;
    private final int status;
    private final String code;
    private final transient Duration retryAfter;
    private final transient List<RendererTemplateError> templateErrors;

    public RendererException(Kind kind, String code, String message) {
        this(kind, 0, code, message, null, List.of());
    }

    public RendererException(
            Kind kind,
            int status,
            String code,
            String message,
            Duration retryAfter,
            List<RendererTemplateError> templateErrors) {
        super(message);
        this.kind = kind;
        this.status = status;
        this.code = code;
        this.retryAfter = retryAfter;
        this.templateErrors = templateErrors == null ? List.of() : List.copyOf(templateErrors);
    }

    public Kind kind() {
        return kind;
    }

    /** The HTTP status of the renderer's answer, or 0 when there was none. */
    public int status() {
        return status;
    }

    /** The renderer's error code, or a backend code such as {@code RENDERER_UNREACHABLE}. */
    public String code() {
        return code;
    }

    /** How long the renderer asked to wait, or {@code null}. */
    public Duration retryAfter() {
        return retryAfter;
    }

    public List<RendererTemplateError> templateErrors() {
        return templateErrors;
    }
}
