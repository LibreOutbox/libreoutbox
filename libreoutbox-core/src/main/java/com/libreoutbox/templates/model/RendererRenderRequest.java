// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.List;
import java.util.Map;

/** {@code POST /v1/render}: one template with its partials for up to 1,000 recipients. */
public record RendererRenderRequest(
        RendererTemplate template, Map<String, String> partials, List<RendererItem> items) {
    @Override
    public String toString() {
        return "RendererRenderRequest[items=" + items.size() + "]";
    }
}
