// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.Map;
import java.util.UUID;

/**
 * One recipient of a batch render: an identifier the caller chooses (a message id) and the template
 * variables ({@code contact}, {@code data}, {@code unsubscribeUrl}, ...).
 */
public record RenderRequest(UUID id, Map<String, ?> variables) {
    /** Omits the variables, which contain personal data. */
    @Override
    public String toString() {
        return "RenderRequest[id=" + id + "]";
    }
}
