// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import com.libreoutbox.identity.service.PasswordHasher;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

/** Minimal application for integration tests; LibreOutbox core is loaded by auto-configuration. */
@SpringBootApplication
public class IntegrationTestApplication {
    /**
     * Argon2id with minimal cost. Hundreds of scenarios sign up and sign in, and with the
     * production parameters password hashing took about a fifth of the suite's CPU time; unit tests
     * cover the production parameters.
     */
    @Bean
    @Primary
    PasswordHasher fastPasswordHasher() {
        return new PasswordHasher(new Argon2PasswordEncoder(16, 32, 1, 8, 1));
    }
}
