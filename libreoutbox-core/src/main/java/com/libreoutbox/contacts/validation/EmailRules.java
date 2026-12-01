// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.validation;

/**
 * Syntax check of contact email addresses: one {@code @}, a local part of at most 64 characters and
 * a domain of dot-separated labels. Whitespace, line breaks and other control characters, and the
 * address and header delimiters {@code <>()[]\,;:"} are rejected, so an address is always a single
 * plain header value. Internationalized (non-ASCII) addresses are accepted.
 */
public final class EmailRules {
    public static final int MAX_LENGTH = 320;
    public static final String MESSAGE = "must be a well-formed email address";

    private static final int MAX_LOCAL_LENGTH = 64;
    private static final int MAX_LABEL_LENGTH = 63;
    private static final String FORBIDDEN = "<>()[]\\,;:\"";

    private EmailRules() {}

    public static boolean isValid(String email) {
        if (email == null || email.length() > MAX_LENGTH) {
            return false;
        }

        int at = email.indexOf('@');

        if (at <= 0 || at != email.lastIndexOf('@')) {
            return false;
        }

        String local = email.substring(0, at);
        String domain = email.substring(at + 1);

        return isValidLocalPart(local) && isValidDomain(domain);
    }

    private static boolean isValidLocalPart(String local) {
        return local.length() <= MAX_LOCAL_LENGTH
                && !local.startsWith(".")
                && !local.endsWith(".")
                && !local.contains("..")
                && hasOnlyAllowedCharacters(local);
    }

    private static boolean isValidDomain(String domain) {
        String[] labels = domain.split("\\.", -1);

        if (labels.length < 2) {
            return false;
        }

        for (String label : labels) {
            if (!isValidLabel(label)) {
                return false;
            }
        }

        return true;
    }

    private static boolean isValidLabel(String label) {
        return !label.isEmpty()
                && label.length() <= MAX_LABEL_LENGTH
                && !label.startsWith("-")
                && !label.endsWith("-")
                && hasOnlyAllowedCharacters(label);
    }

    private static boolean hasOnlyAllowedCharacters(String value) {
        return value.codePoints()
                .noneMatch(c ->
                        Character.isWhitespace(c)
                                || Character.isISOControl(c)
                                || Character.isSpaceChar(c)
                                || FORBIDDEN.indexOf(c) >= 0);
    }
}
