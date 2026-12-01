// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.crypto.Hashes;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * Format of first-run setup codes: 12 characters of Crockford's Base32 alphabet (no I, L, O, U, so
 * codes read aloud or copied from a terminal are unambiguous), grouped as {@code XXXX-XXXX-XXXX}.
 * That is 60 bits of entropy, far beyond what the rate-limited setup endpoint lets anyone guess.
 * Comparison ignores case, dashes and whitespace.
 */
final class SetupCodes {
    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final int LENGTH = 12;
    private static final int GROUP = 4;
    private static final SecureRandom RANDOM = new SecureRandom();

    private SetupCodes() {}

    static String generate() {
        StringBuilder code = new StringBuilder(LENGTH + LENGTH / GROUP);

        for (int index = 0; index < LENGTH; index++) {
            if (index > 0 && index % GROUP == 0) {
                code.append('-');
            }

            code.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        }

        return code.toString();
    }

    /** The stored form of a code: SHA-256 of its normalized value. */
    static String hash(String code) {
        return Hashes.sha256Hex(normalize(code));
    }

    static String normalize(String code) {
        return code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }
}
