// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.time.Duration;
import java.util.UUID;

/**
 * The outcome of rendering one recipient of a batch.
 *
 * @param id the request's identifier
 * @param email the rendered email, or {@code null} when rendering failed
 * @param errorCode {@code null} on success; {@code TEMPLATE_UNAVAILABLE} (the revision no longer
 *     exists), {@code TEMPLATE_INVALID} (the revision fails the renderer's current rules), a
 *     renderer item code such as {@code RENDER_MISSING_VARIABLE} or {@code RENDER_FAILED} (all
 *     permanent), or {@code RENDERER_UNAVAILABLE} (temporary: try again after {@code retryAfter})
 * @param retryAfter when to try again, set only with {@code RENDERER_UNAVAILABLE}
 */
public record RenderResult(UUID id, RenderedEmail email, String errorCode, Duration retryAfter) {
    public static final String TEMPLATE_UNAVAILABLE = "TEMPLATE_UNAVAILABLE";
    public static final String TEMPLATE_INVALID = "TEMPLATE_INVALID";
    public static final String RENDER_FAILED = "RENDER_FAILED";
    public static final String RENDERER_UNAVAILABLE = "RENDERER_UNAVAILABLE";

    public RenderResult(UUID id, RenderedEmail email, String errorCode) {
        this(id, email, errorCode, null);
    }

    public boolean succeeded() {
        return email != null;
    }

    /** Whether the failure is temporary (the renderer could not be reached). */
    public boolean retryable() {
        return RENDERER_UNAVAILABLE.equals(errorCode);
    }
}
