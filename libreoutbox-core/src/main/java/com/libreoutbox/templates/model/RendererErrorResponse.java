// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.List;

/** The renderer's error envelope (the backend's own error shape). */
public record RendererErrorResponse(Detail error) {
    /**
     * The error detail.
     *
     * @param code a stable code such as {@code TEMPLATE_INVALID} or {@code RENDERER_BUSY}
     * @param message a safe message
     * @param templateErrors set with {@code TEMPLATE_INVALID}
     */
    public record Detail(String code, String message, List<RendererTemplateError> templateErrors) {}
}
