// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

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

    @Test
    void given_attributeAndToken_when_expandFor_then_bothAreSubstitutedAndEncoded() {
        // GIVEN
        LinkTemplate template =
                LinkTemplate.of(
                        "https://api.example.org/p/{contact.attributes.prefs}/unsubscribe"
                                + "?emailReference={token}");

        // WHEN
        Optional<String> url =
                template.expandFor(TOKEN, UUID.randomUUID(), Map.of("prefs", "a/b c"));

        // THEN
        assertThat(template.attribute()).contains("prefs");
        assertThat(url)
                .contains(
                        "https://api.example.org/p/a%2Fb%20c/unsubscribe?emailReference=" + TOKEN);
        assertThat(template.matches(url.orElseThrow())).isTrue();
    }

    @ParameterizedTest
    @MethodSource("unusableAttributes")
    void given_unusableAttribute_when_expandFor_then_empty(Map<String, Object> attributes) {
        // GIVEN
        LinkTemplate template =
                LinkTemplate.of("https://example.com/p/{contact.attributes.prefs}?r={token}");

        // WHEN
        Optional<String> url = template.expandFor(TOKEN, UUID.randomUUID(), attributes);

        // THEN
        assertThat(url).isEmpty();
    }

    static Stream<Map<String, Object>> unusableAttributes() {
        return Stream.of(
                Map.of(),
                Map.of("prefs", 42),
                Map.of("prefs", " "),
                Map.of("prefs", WorkspaceEmailLinks.PREVIEW_TOKEN),
                Map.of("prefs", ".."),
                Map.of("prefs", "a\nb"),
                Map.of("prefs", "x".repeat(LinkTemplate.MAX_ATTRIBUTE_LENGTH + 1)),
                Map.of("prefs", "/".repeat(LinkTemplate.MAX_ATTRIBUTE_LENGTH / 3 + 1)));
    }

    @Test
    void given_attributeTemplate_when_expandWithToken_then_tokenFillsEveryPlaceholder() {
        // GIVEN
        LinkTemplate template =
                LinkTemplate.of("https://example.com/p/{contact.attributes.prefs}?r={token}");

        // WHEN
        String preview = template.expand(WorkspaceEmailLinks.PREVIEW_TOKEN);

        // THEN
        assertThat(preview).isEqualTo("https://example.com/p/preview?r=preview");
    }

    @Test
    void given_messageReference_when_expanded_then_onlyDeliveryCarriesTheMessageId() {
        // GIVEN
        UUID id = UUID.randomUUID();
        LinkTemplate template = LinkTemplate.of("https://example.org/u/{token}?ref={message.id}");

        // WHEN
        String delivery = template.expandFor(TOKEN, id, Map.of()).orElseThrow();
        String preview = template.expand(WorkspaceEmailLinks.PREVIEW_TOKEN);

        // THEN
        assertThat(delivery).isEqualTo("https://example.org/u/" + TOKEN + "?ref=" + id);
        assertThat(template.matches(delivery)).isTrue();
        assertThat(preview).isEqualTo("https://example.org/u/preview?ref=preview");
    }

    @Test
    void given_tokenOnlyTemplate_when_expandFor_then_attributesAreIgnored() {
        // GIVEN
        LinkTemplate template = LinkTemplate.of("https://example.com/u/{token}");

        // WHEN
        Optional<String> url = template.expandFor(TOKEN, UUID.randomUUID(), Map.of());

        // THEN
        assertThat(template.attribute()).isEmpty();
        assertThat(url).contains("https://example.com/u/" + TOKEN);
    }
}
