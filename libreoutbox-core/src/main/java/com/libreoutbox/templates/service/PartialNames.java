// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the partial names a template source mentions ({@code {{> name}}}, {@code {{#> name}}},
 * quoted or bracketed names). This is a lexical scan, not template execution: it only decides which
 * partials to send to the renderer, which parses the template itself. A superset is harmless (the
 * renderer parses only partials the template reaches); a name it misses makes the renderer report
 * {@code TEMPLATE_PARTIAL_NOT_FOUND}.
 */
final class PartialNames {
    private static final Pattern REFERENCE =
            Pattern.compile(
                    "\\{\\{~?\\s*(?:#\\s*)?>\\s*(?:\"([^\"]{1,128})\"|'([^']{1,128})'"
                            + "|\\[([^\\]]{1,128})\\]|([^\\s}~()\"'\\[]{1,128}))");

    private PartialNames() {}

    /** The partial names mentioned in the texts, in order of appearance ({@code null}s skipped). */
    static Set<String> in(String... texts) {
        Set<String> names = new LinkedHashSet<>();

        for (String text : texts) {
            if (text != null) {
                collect(text, names);
            }
        }

        return names;
    }

    private static void collect(String text, Set<String> names) {
        Matcher matcher = REFERENCE.matcher(text);

        while (matcher.find()) {
            String name = firstGroup(matcher);

            if (!name.isEmpty() && !name.startsWith("@")) {
                names.add(name);
            }
        }
    }

    private static String firstGroup(Matcher matcher) {
        for (int group = 1; group <= matcher.groupCount(); group++) {
            if (matcher.group(group) != null) {
                return matcher.group(group);
            }
        }

        return "";
    }
}
