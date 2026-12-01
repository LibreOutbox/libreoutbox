// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * A client's {@code q} search parameter, classified so features only run cheap, indexed lookups: an
 * exact id when it is a UUID, otherwise exact matches and left-anchored prefixes ({@code LIKE
 * 'term%'}, served by an index range scan). Searching for a contained substring ({@code LIKE
 * '%term%'}) is never offered because it scans every row of the workspace.
 *
 * @param value the trimmed term
 * @param uuid the term as a UUID, or {@code null}
 */
public record SearchTerm(String value, @Nullable UUID uuid) {
    /** Longest accepted term; longer terms cannot match any indexed column. */
    public static final int MAX_LENGTH = 320;

    /** Escape character of the prefix patterns. */
    public static final char ESCAPE = '\\';

    private static final Pattern UUID_PATTERN =
            Pattern.compile(
                    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    /** Identifiers, keys and tokens: no whitespace. */
    private static final Pattern TOKEN = Pattern.compile("^\\S+$");

    /** The classified term, or empty for a missing or blank {@code q}. */
    public static Optional<SearchTerm> of(@Nullable String q) {
        if (q == null || q.isBlank()) {
            return Optional.empty();
        }

        String value = q.strip();

        if (value.length() > MAX_LENGTH) {
            value = value.substring(0, MAX_LENGTH);
        }

        UUID uuid = UUID_PATTERN.matcher(value).matches() ? UUID.fromString(value) : null;

        return Optional.of(new SearchTerm(value, uuid));
    }

    public boolean isUuid() {
        return uuid != null;
    }

    /** Whether the term looks like (part of) an email address. */
    public boolean isEmail() {
        return value.indexOf('@') >= 0 && isToken();
    }

    /** Whether the term is a single token (a key, an external id, a provider id, ...). */
    public boolean isToken() {
        return TOKEN.matcher(value).matches();
    }

    /** The term in lower case, as email addresses and keys are stored. */
    public String lowerCase() {
        return value.toLowerCase(Locale.ROOT);
    }

    /** A {@code LIKE} pattern for values starting with {@code prefix}, wildcards escaped. */
    public static String prefixPattern(String prefix) {
        String escaped = prefix.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");

        return escaped + "%";
    }
}
