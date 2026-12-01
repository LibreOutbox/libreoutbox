// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A URL template with {@code {token}} and {@code {index}} placeholders, split once into literal
 * parts so building a link on the delivery path is a few string appends. Only trusted or validated
 * templates are compiled ({@code EmailLinkTemplateValidator} keeps placeholders out of the host).
 *
 * <p>Values are percent-encoded down to RFC 3986 unreserved characters ({@code A-Z a-z 0-9 - . _
 * ~}), the characters that are literal in every path segment and query component, so a value can
 * never add a path segment, a query parameter or a fragment wherever the placeholder stands. Tokens
 * are URL-safe base64 and indexes are digits, so in practice nothing changes.
 */
public final class LinkTemplate {
    public static final String TOKEN = "{token}";
    public static final String INDEX = "{index}";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(token|index)\\}");

    /** What a substituted value looks like after encoding; used to recognise generated links. */
    private static final String ENCODED_VALUE = "[A-Za-z0-9._~%-]+";

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private final String template;
    private final List<String> literals;
    private final List<Boolean> tokenHoles;
    private final Pattern generated;

    private LinkTemplate(String template) {
        this.template = template;
        List<String> parts = new ArrayList<>();
        List<Boolean> holes = new ArrayList<>();
        StringBuilder pattern = new StringBuilder();
        Matcher matcher = PLACEHOLDER.matcher(template);
        int start = 0;

        while (matcher.find()) {
            String literal = template.substring(start, matcher.start());
            parts.add(literal);
            holes.add("token".equals(matcher.group(1)));
            pattern.append(Pattern.quote(literal)).append(ENCODED_VALUE);
            start = matcher.end();
        }

        String tail = template.substring(start);
        parts.add(tail);
        pattern.append(Pattern.quote(tail));
        this.literals = List.copyOf(parts);
        this.tokenHoles = List.copyOf(holes);
        this.generated = Pattern.compile(pattern.toString());
    }

    /** Compiles a trusted or validated template. */
    public static LinkTemplate of(String template) {
        return new LinkTemplate(template);
    }

    /** The template as configured. */
    public String template() {
        return template;
    }

    /** The link for a token; an {@code {index}} placeholder becomes {@code 0}. */
    public String expand(String token) {
        return expand(token, 0);
    }

    /** The link for a token and a link index. */
    public String expand(String token, int index) {
        String encodedToken = encode(token);
        StringBuilder url = new StringBuilder(template.length() + encodedToken.length() + 8);

        for (int part = 0; part < literals.size(); part++) {
            url.append(literals.get(part));

            if (part < tokenHoles.size()) {
                url.append(tokenHoles.get(part) ? encodedToken : Integer.toString(index));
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
