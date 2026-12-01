// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.List;

/**
 * The renderer's result for one recipient.
 *
 * @param id the request item's id
 * @param status {@code OK} or {@code ERROR}
 * @param output the rendered parts when {@code OK}
 * @param warnings for example {@code UNSAFE_URL_REMOVED}
 * @param error the reason when {@code ERROR}
 */
public record RendererItemResult(
        String id,
        String status,
        RendererOutput output,
        List<String> warnings,
        RendererItemError error) {
    public static final String OK = "OK";

    /** The item error code the renderer marks as transient: render the item again. */
    public static final String BATCH_OUTPUT_LIMIT = "RENDER_BATCH_OUTPUT_LIMIT_EXCEEDED";

    /** A failed result created by the backend (for example after splitting a batch). */
    public static RendererItemResult failed(String id, String code, String message) {
        return new RendererItemResult(
                id, "ERROR", null, List.of(), new RendererItemError(code, message));
    }

    public boolean succeeded() {
        return OK.equals(status) && output != null;
    }

    public boolean transientFailure() {
        return error != null && BATCH_OUTPUT_LIMIT.equals(error.code());
    }
}
