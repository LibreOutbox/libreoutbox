// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

import java.util.List;

/**
 * The renderer's validation result.
 *
 * @param valid whether the template can be rendered
 * @param errors the problems found (at most 100)
 * @param variables the data paths the template reads, such as {@code contact.email} or {@code
 *     data.items[].name}
 * @param partials the supplied partials the template uses, directly or indirectly
 */
public record RendererValidation(
        boolean valid,
        List<RendererTemplateError> errors,
        List<String> variables,
        List<String> partials) {
    public RendererValidation {
        errors = errors == null ? List.of() : List.copyOf(errors);
        variables = variables == null ? List.of() : List.copyOf(variables);
        partials = partials == null ? List.of() : List.copyOf(partials);
    }
}
