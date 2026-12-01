// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.mail.Session;
import jakarta.mail.Transport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SmtpTransportPoolTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");

    private final SmtpTransportPool pool =
            new SmtpTransportPool(
                    SmtpTestSupport.properties(Duration.ofSeconds(5)),
                    Clock.fixed(NOW, ZoneOffset.UTC));
    private final SmtpTransportPool.Key key = new SmtpTransportPool.Key(UUID.randomUUID(), 1);
    private final Session session = Session.getInstance(new Properties());

    @Test
    void given_healthySession_when_release_then_sessionIsKeptIdle() throws Exception {
        // GIVEN
        Transport transport = connectedTransport();
        SmtpTransportPool.Lease lease = pool.borrow(key, session, ignored -> transport);

        // WHEN
        pool.release(lease, true);

        // THEN
        assertThat(pool.idleSessions()).isEqualTo(1);
        verify(transport, never()).close();
    }

    @Test
    void given_laneRemovedWhileSessionInUse_when_release_then_sessionIsClosed() throws Exception {
        // GIVEN
        Transport transport = connectedTransport();
        SmtpTransportPool.Lease lease = pool.borrow(key, session, ignored -> transport);
        pool.close();

        // WHEN
        pool.release(lease, true);

        // THEN
        assertThat(pool.idleSessions()).isZero();
        verify(transport).close();
    }

    @Test
    void given_idleSession_when_close_then_sessionIsClosed() throws Exception {
        // GIVEN
        Transport transport = connectedTransport();
        pool.release(pool.borrow(key, session, ignored -> transport), true);

        // WHEN
        pool.close();

        // THEN
        assertThat(pool.idleSessions()).isZero();
        verify(transport).close();
    }

    private static Transport connectedTransport() {
        Transport transport = mock(Transport.class);
        when(transport.isConnected()).thenReturn(true);

        return transport;
    }
}
