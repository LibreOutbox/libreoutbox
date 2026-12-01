// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.templates.model.RenderedParts;
import com.libreoutbox.templates.model.RendererOutput;
import org.junit.jupiter.api.Test;

class RenderedOutputsTest {

    @Test
    void given_outputWithPreheaderAndNoText_when_toParts_then_preheaderIsHiddenAndTextDerived() {
        // GIVEN
        RendererOutput output =
                new RendererOutput(
                        "Hi\r\nthere", "Soon", "<html><body><p>Hello</p></body></html>", null);

        // WHEN
        RenderedParts parts = RenderedOutputs.toParts(output);

        // THEN
        assertThat(parts.subject()).isEqualTo("Hi there");
        assertThat(parts.html()).contains("Soon").contains("display:none");
        assertThat(parts.text()).contains("Hello");
    }

    @Test
    void given_outputWithText_when_toParts_then_theRenderedTextIsKept() {
        // GIVEN
        RendererOutput output = new RendererOutput("S", null, "<p>H</p>", "Plain");

        // WHEN
        RenderedParts parts = RenderedOutputs.toParts(output);

        // THEN
        assertThat(parts.html()).isEqualTo("<p>H</p>");
        assertThat(parts.text()).isEqualTo("Plain");
    }
}
