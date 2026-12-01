// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.crypto;

import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;
import javax.net.ssl.SSLContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Reports at start-up whether outbound TLS (SMTP, provider APIs, webhooks, client metadata
 * documents, PostgreSQL) offers hybrid post-quantum key exchange. Every outbound connection uses
 * the JDK's TLS stack, which enables {@code X25519MLKEM768} by default from JDK 25.0.5 (JEP 527
 * backport); on older runtimes, or when {@code jdk.tls.namedGroups} leaves it out, recorded traffic
 * could be decrypted later by a quantum computer ("harvest now, decrypt later"), so a warning asks
 * the operator to upgrade.
 */
@Slf4j
@Component
public class PostQuantumTlsCheck {
    static final String HYBRID_GROUP = "X25519MLKEM768";

    @EventListener(ApplicationReadyEvent.class)
    public void report() {
        String[] groups = defaultNamedGroups();

        if (offersHybridKeyExchange(groups)) {
            log.info("Outbound TLS offers hybrid post-quantum key exchange ({})", HYBRID_GROUP);
        } else {
            log.warn(
                    "Outbound TLS does not offer hybrid post-quantum key exchange ({}): run on JDK"
                            + " 25.0.5 or later and do not remove it from jdk.tls.namedGroups"
                            + " (Java {})",
                    HYBRID_GROUP,
                    Runtime.version());
        }
    }

    /** Whether the named groups include the hybrid ML-KEM group (names are case-insensitive). */
    static boolean offersHybridKeyExchange(String[] namedGroups) {
        return namedGroups != null
                && Arrays.stream(namedGroups)
                        .anyMatch(group -> HYBRID_GROUP.equals(group.toUpperCase(Locale.ROOT)));
    }

    private static String[] defaultNamedGroups() {
        try {
            return SSLContext.getDefault().getDefaultSSLParameters().getNamedGroups();
        } catch (NoSuchAlgorithmException exception) {
            return new String[0];
        }
    }
}
