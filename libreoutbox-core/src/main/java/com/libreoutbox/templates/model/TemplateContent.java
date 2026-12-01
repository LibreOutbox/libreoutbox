// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.model;

/**
 * The renderable content of a template draft or revision.
 *
 * @param category the template category
 * @param subject the subject template
 * @param preheader the preview text template, or {@code null}
 * @param html the HTML body template
 * @param text the plain-text template, or {@code null} to derive the text from the HTML
 */
public record TemplateContent(
        TemplateCategory category, String subject, String preheader, String html, String text) {}
