// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.validation;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Event names: 1-100 letters, digits, '_', '.', ':' or '-', such as {@code order.completed}. The
 * prefixes {@code email.}, {@code contact.} and {@code system.} are reserved for events that
 * LibreOutbox emits itself.
 */
public final class EventNames {
    public static final String PATTERN = "[A-Za-z0-9_.:-]{1,100}";
    public static final String MESSAGE = "must be 1-100 letters, digits, '_', '.', ':' or '-'";

    private static final Pattern COMPILED = Pattern.compile(PATTERN);
    private static final List<String> RESERVED_PREFIXES = List.of("email.", "contact.", "system.");

    private EventNames() {}

    public static boolean isValid(String name) {
        return name != null && COMPILED.matcher(name).matches();
    }

    /** Reserved names are compared case-insensitively so {@code Email.sent} is reserved too. */
    public static boolean isReserved(String name) {
        String lower = name.toLowerCase(Locale.ROOT);

        return RESERVED_PREFIXES.stream().anyMatch(lower::startsWith);
    }
}
