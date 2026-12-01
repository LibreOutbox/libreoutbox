// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.Map;

/** {@code POST /v1/validate}: the template and the partials it may use, by name. */
public record RendererValidateRequest(RendererTemplate template, Map<String, String> partials) {
    @Override
    public String toString() {
        return "RendererValidateRequest[partials=" + partials.keySet() + "]";
    }
}
