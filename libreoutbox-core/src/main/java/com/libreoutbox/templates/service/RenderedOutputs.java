// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.templates.engine.HtmlText;
import com.libreoutbox.templates.model.RenderedParts;
import com.libreoutbox.templates.model.RendererOutput;
import java.util.regex.Pattern;

/**
 * Turns renderer output into an email: a single-line subject, the HTML with the hidden preheader,
 * and the text part (rendered from the text template, or derived from the HTML without one). This
 * only post-processes rendered output; it never executes template code.
 */
final class RenderedOutputs {
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Cntrl}]+");

    private RenderedOutputs() {}

    static RenderedParts toParts(RendererOutput output) {
        String body = output.html() == null ? "" : output.html();
        String text = output.text() != null ? output.text() : HtmlText.toText(body);
        String preheader = output.preheader() == null ? "" : singleLine(output.preheader());
        String html = preheader.isEmpty() ? body : HtmlText.injectPreheader(body, preheader);

        return new RenderedParts(
                singleLine(output.subject() == null ? "" : output.subject()), html, text);
    }

    /** Collapses line breaks and control characters, which must never reach a header. */
    static String singleLine(String value) {
        return WHITESPACE.matcher(value).replaceAll(" ").strip();
    }
}
