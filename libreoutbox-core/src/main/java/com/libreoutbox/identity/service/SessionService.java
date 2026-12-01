// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.crypto.SecureTokens;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.entity.UserSession;
import com.libreoutbox.identity.repository.UserRepository;
import com.libreoutbox.identity.repository.UserSessionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opaque server-side sessions. The raw token only ever exists in the cookie; the database keeps its
 * SHA-256 hash. Sessions expire absolutely after {@code sessionTtl} and after {@code
 * sessionIdleTimeout} without activity, and can be revoked individually or per user.
 */
@Service
@RequiredArgsConstructor
public class SessionService {
    /** Avoids a database write on every request; idle expiry is accurate to this granularity. */
    private static final Duration TOUCH_INTERVAL = Duration.ofMinutes(5);

    private static final int MAX_USER_AGENT_LENGTH = 255;

    private final UserSessionRepository sessions;
    private final UserRepository users;
    private final LibreOutboxProperties properties;
    private final Clock clock;

    /** Starts a session and returns the raw token for the cookie. */
    @Transactional
    public String create(UUID userId, String userAgent) {
        String token = SecureTokens.urlSafe();
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.identity().sessionTtl());
        sessions.save(
                new UserSession(
                        userId, Hashes.sha256Hex(token), now, expiresAt, truncate(userAgent)));

        return token;
    }

    /** Resolves a raw token to its active user, extending the idle window. */
    @Transactional
    public Optional<UUID> authenticate(String token) {
        if (token == null || token.isBlank() || token.length() > 128) {
            return Optional.empty();
        }

        Instant now = clock.instant();

        return sessions.findByTokenHash(Hashes.sha256Hex(token))
                .filter(session -> isUsable(session, now))
                .filter(session ->
                        users.findById(session.getUserId()).map(User::isActive).orElse(false))
                .map(session -> touch(session, now));
    }

    @Transactional
    public void revoke(String token) {
        if (token == null || token.isBlank()) {
            return;
        }

        sessions.findByTokenHash(Hashes.sha256Hex(token))
                .ifPresent(session -> session.setRevokedAt(clock.instant()));
    }

    /** Revokes every session of the user except the one with {@code keepToken} (may be null). */
    @Transactional
    public void revokeAll(UUID userId, String keepToken) {
        String keepHash = keepToken == null ? null : Hashes.sha256Hex(keepToken);
        Instant now = clock.instant();

        sessions.findByUserIdAndRevokedAtIsNull(userId).stream()
                .filter(session -> !session.getTokenHash().equals(keepHash))
                .forEach(session -> session.setRevokedAt(now));
    }

    @Transactional
    public void deleteExpired() {
        sessions.deleteExpired(clock.instant().minus(Duration.ofDays(1)));
    }

    private boolean isUsable(UserSession session, Instant now) {
        boolean revoked = session.getRevokedAt() != null;
        boolean expired = !now.isBefore(session.getExpiresAt());
        boolean idle =
                !now.isBefore(
                        session.getLastSeenAt().plus(properties.identity().sessionIdleTimeout()));

        return !revoked && !expired && !idle;
    }

    private UUID touch(UserSession session, Instant now) {
        if (session.getLastSeenAt().plus(TOUCH_INTERVAL).isBefore(now)) {
            sessions.touch(session.getId(), now, now.minus(TOUCH_INTERVAL));
        }

        return session.getUserId();
    }

    private static String truncate(String userAgent) {
        if (userAgent == null) {
            return null;
        }

        return userAgent.length() <= MAX_USER_AGENT_LENGTH
                ? userAgent
                : userAgent.substring(0, MAX_USER_AGENT_LENGTH);
    }
}
