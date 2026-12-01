// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.validation;

import java.util.Locale;

/** Canonical form of email addresses used for lookups and uniqueness. */
public final class EmailAddresses {
    private EmailAddresses() {}

    /**
     * Trims and lower-cases an address. The local part is technically case-sensitive, but no
     * mainstream provider treats it so, and case-insensitive matching prevents duplicate contacts
     * and accounts.
     */
    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
