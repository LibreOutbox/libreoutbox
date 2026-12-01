// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.testkit.EmailProviderContractTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.extension.RegisterExtension;

/** The SPI contract against a GreenMail SMTP server. */
class SmtpProviderContractTest extends EmailProviderContractTest {
    @RegisterExtension
    static final GreenMailExtension SMTP =
            new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort())
                    .withConfiguration(
                            GreenMailConfiguration.aConfig()
                                    .withUser(SmtpTestSupport.USER, SmtpTestSupport.PASSWORD));

    private final SmtpEmailProvider provider = SmtpTestSupport.provider();

    @AfterEach
    void closeProvider() {
        provider.close();
    }

    @Override
    protected EmailProvider provider() {
        return provider;
    }

    @Override
    protected EmailConnection connection() {
        return SmtpTestSupport.connection(
                "127.0.0.1",
                SMTP.getSmtp().getPort(),
                SmtpSecurity.NONE,
                SmtpTestSupport.USER,
                SmtpTestSupport.PASSWORD);
    }

    @Override
    protected Optional<EmailConnection> givenTemporaryFailure() {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return Optional.of(
                    SmtpTestSupport.connection(
                            "127.0.0.1",
                            socket.getLocalPort(),
                            SmtpSecurity.NONE,
                            null,
                            "pw-not-leaked"));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    @Override
    protected int receivedCount() {
        return SMTP.getReceivedMessages().length;
    }
}
