// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.identity.entity.Installation;
import com.libreoutbox.identity.repository.InstallationRepository;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one-time code that protects first-run setup, so a stranger who reaches a fresh installation
 * first cannot claim it.
 *
 * <p>Until setup is complete, every start of an API node generates a new code, stores only its
 * SHA-256 hash and prints the code once in a banner in the server log. This is the only place where
 * LibreOutbox deliberately logs a secret: the log is the one channel an operator is guaranteed to
 * have before any account exists, the code is useless once setup is complete (its hash is deleted
 * then, and the setup endpoint answers 410), and each restart invalidates the previous code.
 * Operators who cannot read logs, or run several nodes, configure {@code
 * libreoutbox.identity.setup-code} instead; that code is never printed or stored.
 */
@Service
public class SetupCodeService {
    /** Dedicated logger, so the banner stays visible when application log levels are reduced. */
    private static final Logger BANNER = LoggerFactory.getLogger("com.libreoutbox.setup");

    private final InstallationRepository installations;
    private final String configuredCode;

    public SetupCodeService(
            InstallationRepository installations, LibreOutboxProperties properties) {
        this.installations = installations;
        this.configuredCode = properties.identity().setupCode();
    }

    /**
     * Prepares the setup code on start-up.
     *
     * @return the generated code, empty when setup is complete or a code is configured
     */
    @Transactional
    public Optional<String> initialize() {
        Installation installation = lockInstallation();

        if (installation.getSetupCompletedAt() != null) {
            installation.setSetupCodeHash(null);

            return Optional.empty();
        }

        if (isConfigured()) {
            installation.setSetupCodeHash(null);
            BANNER.warn(configuredBanner());

            return Optional.empty();
        }

        String code = SetupCodes.generate();
        installation.setSetupCodeHash(SetupCodes.hash(code));
        BANNER.warn(generatedBanner(code));

        return Optional.of(code);
    }

    /** Whether the presented code is the current one; compares hashes in constant time. */
    public boolean matches(Installation installation, String presented) {
        String expected =
                isConfigured() ? SetupCodes.hash(configuredCode) : installation.getSetupCodeHash();

        if (presented == null || expected == null) {
            return false;
        }

        return Hashes.constantTimeEquals(expected, SetupCodes.hash(presented));
    }

    /** Invalidates the code once setup is complete. */
    public void invalidate(Installation installation) {
        installation.setSetupCodeHash(null);
    }

    private boolean isConfigured() {
        return configuredCode != null && !configuredCode.isBlank();
    }

    private Installation lockInstallation() {
        return installations
                .lockSingleton()
                .orElseThrow(() -> new IllegalStateException("Installation row is missing"));
    }

    private static String generatedBanner(String code) {
        return String.join(
                System.lineSeparator(),
                "",
                "================================================================",
                "  LibreOutbox is not set up yet.",
                "  Open the dashboard and enter this one-time setup code:",
                "",
                "      " + code,
                "",
                "  The code changes on every restart until setup is complete.",
                "================================================================");
    }

    private static String configuredBanner() {
        return String.join(
                System.lineSeparator(),
                "",
                "================================================================",
                "  LibreOutbox is not set up yet.",
                "  Open the dashboard and enter the setup code configured in",
                "  LIBREOUTBOX_SETUP_CODE.",
                "================================================================");
    }
}
