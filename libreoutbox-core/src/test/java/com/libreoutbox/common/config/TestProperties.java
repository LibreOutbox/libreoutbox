// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.config;

import java.time.Duration;
import java.util.EnumSet;
import java.util.List;

/** Builds {@link LibreOutboxProperties} with defaults for unit tests. */
public final class TestProperties {
    private TestProperties() {}

    public static LibreOutboxProperties defaults() {
        return new LibreOutboxProperties(
                "http://localhost:3000",
                "https://app.example.com",
                EnumSet.allOf(NodeRole.class),
                identity(false, null),
                new LibreOutboxProperties.Security(
                        List.of("/**"), List.of(), 1_048_576, null, 16, Duration.ofSeconds(10)),
                new LibreOutboxProperties.Network(
                        true, Duration.ofSeconds(5), Duration.ofSeconds(5)),
                new LibreOutboxProperties.Encryption(null),
                new LibreOutboxProperties.Delivery(
                        true,
                        Duration.ofSeconds(1),
                        200,
                        16,
                        8,
                        12,
                        Duration.ofMinutes(5),
                        500,
                        Duration.ofSeconds(30),
                        Duration.ofSeconds(30),
                        Duration.ofDays(30)),
                new LibreOutboxProperties.Sequences(
                        true,
                        Duration.ofSeconds(10),
                        100,
                        200,
                        new LibreOutboxProperties.Engine(
                                8,
                                256,
                                64,
                                64,
                                Duration.ofSeconds(5),
                                Duration.ofMinutes(5),
                                3,
                                Duration.ofMinutes(1),
                                1000,
                                true),
                        new LibreOutboxProperties.Webhooks(
                                Duration.ofSeconds(1), 20, Duration.ofMinutes(2))),
                new LibreOutboxProperties.Database(true));
    }

    public static LibreOutboxProperties.Identity identity(boolean signupEnabled, String setupCode) {
        return new LibreOutboxProperties.Identity(
                signupEnabled,
                setupCode,
                Duration.ofDays(14),
                Duration.ofDays(2),
                true,
                5,
                Duration.ofMinutes(15),
                Duration.ofDays(7));
    }

    public static LibreOutboxProperties withIdentity(LibreOutboxProperties.Identity identity) {
        LibreOutboxProperties base = defaults();

        return new LibreOutboxProperties(
                base.publicUrl(),
                base.dashboardUrl(),
                base.roles(),
                identity,
                base.security(),
                base.network(),
                base.encryption(),
                base.delivery(),
                base.sequences(),
                base.database());
    }

    public static LibreOutboxProperties withNetwork(LibreOutboxProperties.Network network) {
        LibreOutboxProperties base = defaults();

        return new LibreOutboxProperties(
                base.publicUrl(),
                base.dashboardUrl(),
                base.roles(),
                base.identity(),
                base.security(),
                network,
                base.encryption(),
                base.delivery(),
                base.sequences(),
                base.database());
    }
}
