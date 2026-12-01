// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.templates.engine.RendererException.Kind;
import com.libreoutbox.templates.model.RendererErrorResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/** Classifies the renderer's error answers (see "Batch-level failures" in its API contract). */
final class RendererErrors {
    static final String TEMPLATE_INVALID = "TEMPLATE_INVALID";

    /** Longest {@code Retry-After} taken from an answer. */
    private static final long MAX_RETRY_AFTER_SECONDS = 3600;

    private RendererErrors() {}

    static RendererException from(int status, String retryAfterHeader, byte[] body) {
        RendererErrorResponse.Detail detail = parse(body);
        String code = detail != null && detail.code() != null ? detail.code() : "HTTP_" + status;
        String message = "The renderer answered " + status + " " + code + ".";

        if (status == 422 && TEMPLATE_INVALID.equals(code)) {
            return new RendererException(
                    Kind.TEMPLATE_INVALID,
                    status,
                    code,
                    message,
                    null,
                    detail.templateErrors() == null ? List.of() : detail.templateErrors());
        }

        if (status == 422 || status == 413) {
            return new RendererException(Kind.BATCH_FAILED, status, code, message, null, null);
        }

        if (status >= 500) {
            return new RendererException(
                    Kind.UNAVAILABLE, status, code, message, retryAfter(retryAfterHeader), null);
        }

        return new RendererException(Kind.REJECTED, status, code, message, null, null);
    }

    /** {@code Retry-After} in seconds (the renderer never sends HTTP dates), or {@code null}. */
    static Duration retryAfter(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }

        try {
            long seconds = Long.parseLong(header.trim());

            return seconds < 0
                    ? null
                    : Duration.ofSeconds(Math.min(seconds, MAX_RETRY_AFTER_SECONDS));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static RendererErrorResponse.Detail parse(byte[] body) {
        if (body == null || body.length == 0) {
            return null;
        }

        try {
            return Json.read(new String(body, StandardCharsets.UTF_8), RendererErrorResponse.class)
                    .error();
        } catch (RuntimeException exception) {
            return null;
        }
    }
}
