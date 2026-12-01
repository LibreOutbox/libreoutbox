// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import com.fasterxml.jackson.annotation.JsonRawValue;

/**
 * One recipient of a render request: the caller's id (a message id) and the render data, already
 * serialized to JSON so its size is known before the request is built.
 */
public record RendererItem(String id, @JsonRawValue String data) {
    /** Omits the data, which contains personal data. */
    @Override
    public String toString() {
        return "RendererItem[id=" + id + "]";
    }
}
