// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.OutboundDestinations;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Connections and providers for the SMTP tests. */
final class SmtpTestSupport {
    static final String USER = "sender@example.org";
    static final String PASSWORD = "secret-password";

    private SmtpTestSupport() {}

    static SmtpProviderProperties properties(Duration readTimeout) {
        return new SmtpProviderProperties(
                Duration.ofSeconds(2),
                readTimeout,
                2,
                100,
                Duration.ofSeconds(30),
                Duration.ofSeconds(5));
    }

    static SmtpEmailProvider provider(OutboundDestinations destinations, Duration readTimeout) {
        return new SmtpEmailProvider(destinations, properties(readTimeout));
    }

    static SmtpEmailProvider provider() {
        return provider(host -> {}, Duration.ofSeconds(5));
    }

    static EmailConnection connection(
            String host, int port, SmtpSecurity security, String username, String password) {
        return connection(UUID.randomUUID(), host, port, security, username, password);
    }

    static EmailConnection connection(
            UUID id,
            String host,
            int port,
            SmtpSecurity security,
            String username,
            String password) {
        Map<String, Object> settings = new HashMap<>();
        settings.put(SmtpSettings.HOST, host);
        settings.put(SmtpSettings.PORT, (long) port);
        settings.put(SmtpSettings.SECURITY, security.name());
        Map<String, String> secrets = new HashMap<>();

        if (username != null) {
            settings.put(SmtpSettings.USERNAME, username);
        }

        if (password != null) {
            secrets.put(SmtpSettings.PASSWORD, password);
        }

        return new EmailConnection(
                id,
                UUID.randomUUID(),
                "SMTP",
                "hello@example.org",
                "Example",
                "reply@example.org",
                settings,
                secrets);
    }
}
