// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.entity.UserSession;
import com.libreoutbox.identity.entity.UserStatus;
import com.libreoutbox.identity.repository.UserRepository;
import com.libreoutbox.identity.repository.UserSessionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SessionServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock private UserSessionRepository sessions;
    @Mock private UserRepository users;

    private SessionService service(Instant now) {
        return new SessionService(
                sessions, users, TestProperties.defaults(), Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void given_user_when_create_then_onlyHashIsPersistedWithAbsoluteExpiry() {
        // GIVEN
        ArgumentCaptor<UserSession> saved = ArgumentCaptor.forClass(UserSession.class);
        when(sessions.save(saved.capture())).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        String token = service(NOW).create(USER_ID, "x".repeat(400));

        // THEN
        assertThat(saved.getValue().getTokenHash())
                .isEqualTo(Hashes.sha256Hex(token))
                .isNotEqualTo(token);
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofDays(14)));
        assertThat(saved.getValue().getUserAgent()).hasSize(255);
    }

    @Test
    void given_activeSession_when_authenticate_then_userAndIdleWindowIsExtended() {
        // GIVEN
        UserSession session =
                new UserSession(
                        USER_ID,
                        Hashes.sha256Hex("token"),
                        NOW.minus(Duration.ofHours(1)),
                        NOW.plus(Duration.ofDays(1)),
                        null);
        when(sessions.findByTokenHash(Hashes.sha256Hex("token"))).thenReturn(Optional.of(session));
        when(users.findById(USER_ID)).thenReturn(Optional.of(new User("a@b.c", "A", "hash", true)));

        // WHEN
        Optional<UUID> user = service(NOW).authenticate("token");

        // THEN
        assertThat(user).contains(USER_ID);
        verify(sessions).touch(session.getId(), NOW, NOW.minus(Duration.ofMinutes(5)));
    }

    @Test
    void given_expiredIdleOrRevokedSession_when_authenticate_then_empty() {
        // GIVEN
        UserSession expired =
                new UserSession(USER_ID, "h1", NOW.minusSeconds(10), NOW.minusSeconds(1), null);
        UserSession idle =
                new UserSession(
                        USER_ID,
                        "h2",
                        NOW.minus(Duration.ofDays(3)),
                        NOW.plus(Duration.ofDays(5)),
                        null);
        UserSession revoked =
                new UserSession(USER_ID, "h3", NOW, NOW.plus(Duration.ofDays(5)), null);
        revoked.setRevokedAt(NOW);
        when(sessions.findByTokenHash(Hashes.sha256Hex("expired")))
                .thenReturn(Optional.of(expired));
        when(sessions.findByTokenHash(Hashes.sha256Hex("idle"))).thenReturn(Optional.of(idle));
        when(sessions.findByTokenHash(Hashes.sha256Hex("revoked")))
                .thenReturn(Optional.of(revoked));

        // WHEN
        var results =
                List.of(
                        service(NOW).authenticate("expired"),
                        service(NOW).authenticate("idle"),
                        service(NOW).authenticate("revoked"));

        // THEN
        assertThat(results).allSatisfy(result -> assertThat(result).isEmpty());
    }

    @Test
    void given_disabledUser_when_authenticate_then_empty() {
        // GIVEN
        User disabled = new User("a@b.c", "A", "hash", true);
        disabled.setStatus(UserStatus.DISABLED);
        UserSession session =
                new UserSession(USER_ID, "h", NOW, NOW.plus(Duration.ofDays(1)), null);
        when(sessions.findByTokenHash(any())).thenReturn(Optional.of(session));
        when(users.findById(USER_ID)).thenReturn(Optional.of(disabled));

        // WHEN
        Optional<UUID> user = service(NOW).authenticate("token");

        // THEN
        assertThat(user).isEmpty();
    }

    @Test
    void given_blankOrOverlongToken_when_authenticate_then_emptyWithoutLookup() {
        // WHEN
        var blank = service(NOW).authenticate(" ");
        var overlong = service(NOW).authenticate("x".repeat(200));
        var nullToken = service(NOW).authenticate(null);

        // THEN
        assertThat(blank).isEmpty();
        assertThat(overlong).isEmpty();
        assertThat(nullToken).isEmpty();
    }

    @Test
    void given_sessions_when_revokeAllExceptCurrent_then_currentSurvives() {
        // GIVEN
        UserSession current =
                new UserSession(
                        USER_ID,
                        Hashes.sha256Hex("current"),
                        NOW,
                        NOW.plus(Duration.ofDays(1)),
                        null);
        UserSession other =
                new UserSession(
                        USER_ID,
                        Hashes.sha256Hex("other"),
                        NOW,
                        NOW.plus(Duration.ofDays(1)),
                        null);
        when(sessions.findByUserIdAndRevokedAtIsNull(USER_ID)).thenReturn(List.of(current, other));

        // WHEN
        service(NOW).revokeAll(USER_ID, "current");

        // THEN
        assertThat(current.getRevokedAt()).isNull();
        assertThat(other.getRevokedAt()).isEqualTo(NOW);
    }

    @Test
    void given_cleanupRun_when_deleteExpired_then_cutoffIsOneDayAgo() {
        // WHEN
        service(NOW).deleteExpired();

        // THEN
        verify(sessions).deleteExpired(NOW.minus(Duration.ofDays(1)));
    }
}
