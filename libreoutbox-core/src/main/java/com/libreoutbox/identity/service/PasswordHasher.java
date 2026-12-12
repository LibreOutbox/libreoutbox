// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Argon2id password hashing (OWASP's first recommendation). {@link #matchesOrBurn} hashes a dummy
 * value when the account does not exist, so response times do not reveal which emails are
 * registered.
 */
@Component
public class PasswordHasher {
    private final PasswordEncoder encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    private final String dummyHash = encoder.encode("timing-equaliser-password");

    public String hash(String password) {
        return encoder.encode(password);
    }

    public boolean matches(String password, String hash) {
        return hash != null && encoder.matches(password, hash);
    }

    /** Verifies the password, or spends the same time on a dummy hash when {@code hash} is null. */
    public boolean matchesOrBurn(String password, String hash) {
        if (hash == null) {
            encoder.matches(password, dummyHash);

            return false;
        }

        return encoder.matches(password, hash);
    }
}
