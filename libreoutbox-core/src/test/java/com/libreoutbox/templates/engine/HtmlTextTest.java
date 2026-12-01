// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class HtmlTextTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "<p>Line<br>break</p>|Line\\nbreak",
                "<a href=\"https://example.com\">https://example.com</a>|https://example.com",
                "<a href=\"mailto:a@example.com\">Mail us</a>|Mail us (mailto:a@example.com)",
                "<a href=\"javascript:alert(1)\">Click</a>|Click",
                "<a href=\"/relative\">Rel</a>|Rel",
                "<div>  spaced   out  </div><div>next</div>|spaced out\\nnext",
                "<table><tr><td>a</td><td>b</td></tr><tr><td>c</td></tr></table>|a b\\nc",
                "<script>alert(1)</script><p>Visible</p>|Visible",
                "<p>one</p>\\n\\n\\n<p>two</p><hr><p>three</p>|one\\n\\ntwo\\n\\nthree",
                "plain <b>bold</b> text|plain bold text"
            })
    void given_html_when_toText_then_readablePlainText(String html, String expected) {
        // WHEN
        String text = HtmlText.toText(html.replace("\\n", "\n"));

        // THEN
        assertThat(text).isEqualTo(expected.replace("\\n", "\n"));
    }
}
