// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Open SMTP sessions per provider, so consecutive batches skip the TCP, TLS and AUTH handshakes.
 * Each key (connection id plus a fingerprint of its settings, so changed settings get fresh
 * sessions) allows a bounded number of sessions in use; idle sessions are closed after the idle
 * timeout, after a number of messages, or when they fail. Thread-safe: a session is pooled only
 * while its lane is still the mapped one, checked atomically with the lane's removal, so a session
 * released to a removed lane is closed instead of kept.
 */
final class SmtpTransportPool implements AutoCloseable {
    private final int maxPerKey;
    private final int maxMessagesPerSession;
    private final Duration idleTimeout;
    private final Duration borrowTimeout;
    private final Clock clock;
    private final Map<Key, Lane> lanes = new ConcurrentHashMap<>();
    private final AtomicReference<Instant> lastSweep = new AtomicReference<>(Instant.EPOCH);

    SmtpTransportPool(SmtpProviderProperties properties, Clock clock) {
        this.maxPerKey = properties.maxConnectionsPerProvider();
        this.maxMessagesPerSession = properties.maxMessagesPerSession();
        this.idleTimeout = properties.idleTimeout();
        this.borrowTimeout = properties.borrowTimeout();
        this.clock = clock;
    }

    /** Opens a connected transport for a key; called when no idle session is available. */
    @FunctionalInterface
    interface Connector {
        Transport connect(Session session) throws MessagingException;
    }

    /** Identifies a pool: the connection and a fingerprint of its settings. */
    record Key(Object connectionId, int fingerprint) {}

    /** A borrowed session; return it with {@link #release}. */
    static final class Lease {
        private final Lane lane;
        private final Transport transport;
        private int sent;
        private Instant idleSince;

        private Lease(Lane lane, Transport transport) {
            this.lane = lane;
            this.transport = transport;
        }

        Transport transport() {
            return transport;
        }

        Session session() {
            return lane.session;
        }
    }

    private static final class Lane {
        private final Key key;
        private final Session session;
        private final Semaphore permits;
        private final Deque<Lease> idle = new ConcurrentLinkedDeque<>();

        private Lane(Key key, Session session, int permits) {
            this.key = key;
            this.session = session;
            this.permits = new Semaphore(permits);
        }
    }

    /**
     * Borrows a session, reusing an idle one when possible.
     *
     * @throws MessagingException when a new session cannot be opened
     * @throws InterruptedException when interrupted while waiting for a free session
     * @throws BusyException when no session became free within the borrow timeout
     */
    Lease borrow(Key key, Session session, Connector connector)
            throws MessagingException, InterruptedException, BusyException {
        sweepIfDue();
        Lane lane = lanes.computeIfAbsent(key, ignored -> new Lane(key, session, maxPerKey));

        if (!lane.permits.tryAcquire(borrowTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
            throw new BusyException();
        }

        try {
            Lease reusable = pollUsable(lane);

            return reusable != null ? reusable : new Lease(lane, connector.connect(lane.session));
        } catch (MessagingException | RuntimeException exception) {
            lane.permits.release();

            throw exception;
        }
    }

    /** Returns a session; unhealthy or used-up sessions are closed. */
    void release(Lease lease, boolean healthy) {
        lease.sent++;
        boolean reusable =
                healthy && lease.sent < maxMessagesPerSession && lease.transport.isConnected();

        if (!reusable || !pool(lease)) {
            closeQuietly(lease.transport);
        }

        lease.lane.permits.release();
    }

    /** Keeps the session idle if its lane is still mapped; returns whether it was kept. */
    private boolean pool(Lease lease) {
        AtomicBoolean pooled = new AtomicBoolean();
        lease.idleSince = clock.instant();
        lanes.computeIfPresent(
                lease.lane.key,
                (key, current) -> {
                    if (current == lease.lane) {
                        current.idle.push(lease);
                        pooled.set(true);
                    }

                    return current;
                });

        return pooled.get();
    }

    int idleSessions() {
        return lanes.values().stream().mapToInt(lane -> lane.idle.size()).sum();
    }

    private Lease pollUsable(Lane lane) {
        Instant oldest = clock.instant().minus(idleTimeout);
        Lease candidate;

        while ((candidate = lane.idle.poll()) != null) {
            if (candidate.idleSince.isAfter(oldest) && candidate.transport.isConnected()) {
                return candidate;
            }

            closeQuietly(candidate.transport);
        }

        return null;
    }

    /** Closes expired idle sessions and forgets empty pools, at most once per idle timeout. */
    private void sweepIfDue() {
        Instant now = clock.instant();
        Instant last = lastSweep.get();

        if (now.isBefore(last.plus(idleTimeout)) || !lastSweep.compareAndSet(last, now)) {
            return;
        }

        Instant oldest = now.minus(idleTimeout);
        lanes.forEach((key, lane) -> {
            lane.idle.removeIf(lease -> {
                boolean expired = !lease.idleSince.isAfter(oldest);

                if (expired) {
                    closeQuietly(lease.transport);
                }

                return expired;
            });

            lanes.computeIfPresent(
                    key, (ignored, current) -> current == lane && unused(lane) ? null : current);
        });
    }

    private boolean unused(Lane lane) {
        return lane.idle.isEmpty() && lane.permits.availablePermits() == maxPerKey;
    }

    @Override
    public void close() {
        for (Key key : List.copyOf(lanes.keySet())) {
            Lane lane = lanes.remove(key);

            if (lane != null) {
                lane.idle.forEach(lease -> closeQuietly(lease.transport));
                lane.idle.clear();
            }
        }
    }

    private static void closeQuietly(Transport transport) {
        try {
            transport.close();
        } catch (MessagingException exception) {
            // Closing a broken session is best effort.
        }
    }

    /** No session became free in time. */
    static final class BusyException extends Exception {
        private static final long serialVersionUID = 1L;

        BusyException() {
            super("No SMTP session became free in time");
        }
    }
}
