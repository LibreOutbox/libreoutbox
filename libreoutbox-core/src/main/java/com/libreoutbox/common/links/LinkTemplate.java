// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * A URL template with {@code {token}}, {@code {index}} and (unsubscribe links only) an optional
 * {@code {message.id}} and one {@code {contact.attributes.<key>}} placeholder, split once into
 * literal parts so building a link on the delivery path is a few string appends. Only trusted or
 * validated templates are compiled ({@code EmailLinkTemplateValidator} keeps placeholders out of
 * the host).
 *
 * <p>Values are percent-encoded down to RFC 3986 unreserved characters ({@code A-Z a-z 0-9 - . _
 * ~}), the characters that are literal in every path segment and query component, so a value can
 * never add a path segment, a query parameter or a fragment wherever the placeholder stands. Tokens
 * are URL-safe base64 and indexes are digits, so in practice nothing changes.
 */
public final class LinkTemplate {
    public static final String TOKEN = "{token}";
    public static final String MESSAGE_ID = "{message.id}";
    public static final String INDEX = "{index}";

    /** A single top-level contact attribute, allowed in unsubscribe links next to the token. */
    public static final Pattern CONTACT_ATTRIBUTE =
            Pattern.compile("\\{contact\\.attributes\\.([A-Za-z0-9_-]{1,64})\\}");

    /** The longest attribute value a link carries, before and after encoding. */
    public static final int MAX_ATTRIBUTE_LENGTH = 256;

    private static final Pattern PLACEHOLDER =
            Pattern.compile("\\{(token|index|message\\.id)\\}|" + CONTACT_ATTRIBUTE.pattern());

    /** What a substituted value looks like after encoding; used to recognise generated links. */
    private static final String ENCODED_VALUE = "[A-Za-z0-9._~%-]+";

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    /** What fills a hole between two literal parts. */
    private enum Hole {
        TOKEN,
        INDEX,
        MESSAGE_ID,
        ATTRIBUTE
    }

    private final String template;
    private final Optional<String> attribute;
    private final List<String> literals;
    private final List<Hole> holes;
    private final Pattern generated;

    private LinkTemplate(String template) {
        this.template = template;
        List<String> parts = new ArrayList<>();
        List<Hole> kinds = new ArrayList<>();
        StringBuilder pattern = new StringBuilder();
        Matcher matcher = PLACEHOLDER.matcher(template);
        String attributeKey = null;
        int start = 0;

        while (matcher.find()) {
            String literal = template.substring(start, matcher.start());
            parts.add(literal);
            kinds.add(hole(matcher));
            pattern.append(Pattern.quote(literal)).append(ENCODED_VALUE);
            start = matcher.end();

            if (matcher.group(2) != null && attributeKey == null) {
                attributeKey = matcher.group(2);
            }
        }

        String tail = template.substring(start);
        parts.add(tail);
        pattern.append(Pattern.quote(tail));
        this.attribute = Optional.ofNullable(attributeKey);
        this.literals = List.copyOf(parts);
        this.holes = List.copyOf(kinds);
        this.generated = Pattern.compile(pattern.toString());
    }

    private static Hole hole(Matcher matcher) {
        if (matcher.group(2) != null) {
            return Hole.ATTRIBUTE;
        }

        return switch (matcher.group()) {
            case TOKEN -> Hole.TOKEN;
            case INDEX -> Hole.INDEX;
            case MESSAGE_ID -> Hole.MESSAGE_ID;
            default -> throw new IllegalStateException("Unknown link placeholder");
        };
    }

    /** Compiles a trusted or validated template. */
    public static LinkTemplate of(String template) {
        return new LinkTemplate(template);
    }

    /** The template as configured. */
    public String template() {
        return template;
    }

    /** The contact attribute the template reads, if it has one. */
    Optional<String> attribute() {
        return attribute;
    }

    /**
     * The link of a message: the token, and the contact attribute's value from the delivery
     * snapshot when the template has one. Empty when that value is missing or unusable (not a
     * string, blank, longer than {@value #MAX_ATTRIBUTE_LENGTH} characters before or after
     * encoding, the preview token, a dot segment or with control characters); values are never
     * coerced.
     */
    public Optional<String> expandFor(
            String token, UUID messageId, Map<String, Object> attributes) {
        if (attribute.isEmpty()) {
            return Optional.of(expandEncoded(encode(token), 0, "", messageId));
        }

        return attributeValue(attributes.get(attribute.get()))
                .map(value -> expandEncoded(encode(token), 0, value, messageId));
    }

    private static Optional<String> attributeValue(Object value) {
        if (!(value instanceof String text)
                || text.length() > MAX_ATTRIBUTE_LENGTH
                || text.isBlank()
                || text.equals(WorkspaceEmailLinks.PREVIEW_TOKEN)
                || text.equals(".")
                || text.equals("..")
                || text.chars().anyMatch(Character::isISOControl)) {
            return Optional.empty();
        }

        String encoded = encode(text);

        return encoded.length() > MAX_ATTRIBUTE_LENGTH ? Optional.empty() : Optional.of(encoded);
    }

    /** The link for a token; an {@code {index}} placeholder becomes {@code 0}. */
    public String expand(String token) {
        return expand(token, 0);
    }

    /**
     * The link for a token and a link index. A contact attribute placeholder also gets the token
     * (previews and test sends pass the preview token). Without a delivery, the message id is
     * always the inert preview marker.
     */
    public String expand(String token, int index) {
        String encoded = encode(token);

        return expandEncoded(encoded, index, encoded, null);
    }

    private String expandEncoded(
            String encodedToken, int index, String encodedAttribute, @Nullable UUID messageId) {
        StringBuilder url =
                new StringBuilder(
                        template.length() + encodedToken.length() + encodedAttribute.length() + 8);

        for (int part = 0; part < literals.size(); part++) {
            url.append(literals.get(part));

            if (part < holes.size()) {
                url.append(
                        switch (holes.get(part)) {
                            case TOKEN -> encodedToken;
                            case INDEX -> Integer.toString(index);
                            case ATTRIBUTE -> encodedAttribute;
                            case MESSAGE_ID ->
                                    messageId == null
                                            ? WorkspaceEmailLinks.PREVIEW_TOKEN
                                            : messageId.toString();
                        });
            }
        }

        return url.toString();
    }

    /** Whether the URL is a link this template generates (for any token and index). */
    public boolean matches(String url) {
        return generated.matcher(url).matches();
    }

    /** Percent-encodes everything except RFC 3986 unreserved characters (UTF-8). */
    static String encode(String value) {
        if (value.chars().allMatch(LinkTemplate::unreserved)) {
            return value;
        }

        StringBuilder encoded = new StringBuilder(value.length() * 3);

        for (byte octet : value.getBytes(StandardCharsets.UTF_8)) {
            if (unreserved(octet & 0xFF)) {
                encoded.append((char) octet);
            } else {
                encoded.append('%').append(HEX[(octet >> 4) & 0x0F]).append(HEX[octet & 0x0F]);
            }
        }

        return encoded.toString();
    }

    private static boolean unreserved(int character) {
        return (character >= 'A' && character <= 'Z')
                || (character >= 'a' && character <= 'z')
                || (character >= '0' && character <= '9')
                || character == '-'
                || character == '.'
                || character == '_'
                || character == '~';
    }

    @Override
    public String toString() {
        return template;
    }
}
