// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

/**
 * A problem the renderer found in a template part or in a partial it uses.
 *
 * @param part {@code subject}, {@code preheader}, {@code html} or {@code text}
 * @param partial the partial the position refers to, or {@code null} for the part itself
 * @param code a stable {@code TEMPLATE_*} code
 * @param message a safe message (never contains render data)
 * @param line 1-based line, or {@code null}
 * @param column 1-based column, or {@code null}
 */
public record RendererTemplateError(
        String part, String partial, String code, String message, Integer line, Integer column) {}
