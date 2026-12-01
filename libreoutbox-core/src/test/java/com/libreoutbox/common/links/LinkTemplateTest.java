// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LinkTemplateTest {
    private static final String TOKEN = "Ab-_09".repeat(7) + "x";

    @Test
    void given_pathAndQueryPlaceholders_when_expand_then_valuesAreSubstituted() {
        // GIVEN
        LinkTemplate path = LinkTemplate.of("https://links.example.com/c/{token}/{index}");
        LinkTemplate query = LinkTemplate.of("https://links.example.com/c?i={index}&t={token}#");

        // WHEN
        String inPath = path.expand(TOKEN, 12);
        String inQuery = query.expand(TOKEN, 3);

        // THEN
        assertThat(inPath).isEqualTo("https://links.example.com/c/" + TOKEN + "/12");
        assertThat(inQuery).isEqualTo("https://links.example.com/c?i=3&t=" + TOKEN + "#");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "a/b | a%2Fb",
                "a&b=c | a%26b%3Dc",
                "a+b c | a%2Bb%20c",
                "a?b#c | a%3Fb%23c",
                "ü | %C3%BC",
                "a~b.c_d-e | a~b.c_d-e",
                "%41 | %2541"
            })
    void given_reservedCharactersInValue_when_expand_then_percentEncoded(
            String value, String encoded) {
        // GIVEN
        LinkTemplate template = LinkTemplate.of("https://example.com/u/{token}?t={token}");

        // WHEN
        String url = template.expand(value);

        // THEN
        assertThat(url).isEqualTo("https://example.com/u/" + encoded + "?t=" + encoded);
    }

    @Test
    void given_templateWithoutIndex_when_expandWithToken_then_onlyTokenIsSubstituted() {
        // GIVEN
        LinkTemplate template = LinkTemplate.of("https://example.com/u?token={token}&x=(1)");

        // WHEN
        String url = template.expand(TOKEN);

        // THEN
        assertThat(url).isEqualTo("https://example.com/u?token=" + TOKEN + "&x=(1)");
        assertThat(template.template()).isEqualTo("https://example.com/u?token={token}&x=(1)");
        assertThat(template).hasToString("https://example.com/u?token={token}&x=(1)");
    }

    @Test
    void given_generatedAndForeignUrls_when_matches_then_onlyGeneratedLinksMatch() {
        // GIVEN
        LinkTemplate template =
                LinkTemplate.of("https://links.example.com/c.x?t={token}&i={index}");

        // WHEN
        boolean generated = template.matches(template.expand(TOKEN, 4));
        boolean otherHost = template.matches("https://links.example.org/c.x?t=a&i=4");
        boolean regexMeta = template.matches("https://links.example.com/cXx?t=a&i=4");
        boolean empty = template.matches("https://links.example.com/c.x?t=&i=4");
        boolean longer = template.matches(template.expand(TOKEN, 4) + "&next=https://evil.example");

        // THEN
        assertThat(generated).isTrue();
        assertThat(otherHost).isFalse();
        assertThat(regexMeta).isFalse();
        assertThat(empty).isFalse();
        assertThat(longer).isFalse();
    }
}
