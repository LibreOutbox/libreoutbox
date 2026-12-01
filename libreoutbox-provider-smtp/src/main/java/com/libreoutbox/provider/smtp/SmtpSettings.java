// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import com.libreoutbox.provider.api.EmailConnection;
import java.util.Optional;

/**
 * The SMTP settings of a connection. {@link #toString()} never includes the password.
 *
 * @param host the SMTP host name or address
 * @param port the TCP port
 * @param security transport security
 * @param username the user name, or {@code null} for unauthenticated submission
 * @param password the decrypted password, or {@code null}
 */
public record SmtpSettings(
        String host, int port, SmtpSecurity security, String username, String password) {
    public static final String HOST = "host";
    public static final String PORT = "port";
    public static final String SECURITY = "security";
    public static final String USERNAME = "username";
    public static final String PASSWORD = "password";

    /** The settings of a connection, or empty when they are incomplete. */
    public static Optional<SmtpSettings> of(EmailConnection connection) {
        String host = connection.text(HOST);
        long port = connection.number(PORT, 0);
        String security = connection.text(SECURITY);

        if (host == null || port < 1 || port > 65535 || security == null) {
            return Optional.empty();
        }

        try {
            return Optional.of(
                    new SmtpSettings(
                            host,
                            (int) port,
                            SmtpSecurity.valueOf(security),
                            connection.text(USERNAME),
                            connection.secret(PASSWORD)));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    public boolean authenticated() {
        return username != null && !username.isEmpty();
    }

    @Override
    public String toString() {
        return "SmtpSettings[host="
                + host
                + ", port="
                + port
                + ", security="
                + security
                + ", username="
                + username
                + ", passwordConfigured="
                + (password != null)
                + "]";
    }
}
