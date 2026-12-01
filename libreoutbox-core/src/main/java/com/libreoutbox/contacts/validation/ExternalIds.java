// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.validation;

import java.util.regex.Pattern;

/**
 * The id of a contact in the client's own system: 1-255 letters, digits, '.', '_', ':', '@' or '-',
 * so ids such as {@code user-42}, {@code crm:1234} or {@code ada@example.com} fit.
 */
public final class ExternalIds {
    public static final String PATTERN = "[A-Za-z0-9._:@-]{1,255}";
    public static final String MESSAGE = "must be 1-255 letters, digits, '.', '_', ':', '@' or '-'";

    private static final Pattern COMPILED = Pattern.compile(PATTERN);

    private ExternalIds() {}

    public static boolean isValid(String externalId) {
        return externalId != null && COMPILED.matcher(externalId).matches();
    }
}
