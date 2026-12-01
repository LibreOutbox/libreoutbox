// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.identity.entity.LoginThrottle;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.entity.UserStatus;
import com.libreoutbox.identity.repository.LoginThrottleRepository;
import com.libreoutbox.identity.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AuthAndThrottleServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock private UserRepository users;
    @Mock private PasswordHasher hasher;
    @Mock private LoginThrottleService throttle;
    @Mock private SessionService sessions;
    @Mock private LoginThrottleRepository throttles;

    @Test
    void given_validCredentials_when_login_then_sessionAndLastLoginAreRecorded() {
        // GIVEN
        User user = new User("ada@example.com", "Ada", "hash", true);
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(user));
        when(hasher.matchesOrBurn("pw", "hash")).thenReturn(true);
        when(sessions.create(any(), anyString())).thenReturn("token");
        AuthService auth = new AuthService(users, hasher, throttle, sessions, CLOCK);

        // WHEN
        AuthService.SignedIn signedIn = auth.login(" Ada@Example.com", "pw", "10.0.0.1", "agent");

        // THEN
        assertThat(signedIn.sessionToken()).isEqualTo("token");
        assertThat(user.getLastLoginAt()).isEqualTo(NOW);
        verify(throttle).reset("ada@example.com");
    }

    @Test
    void given_unknownUser_when_login_then_dummyHashIsBurnedAndFailureRecorded() {
        // GIVEN
        when(users.findByEmail("nobody@example.com")).thenReturn(Optional.empty());
        when(hasher.matchesOrBurn("pw", null)).thenReturn(false);
        AuthService auth = new AuthService(users, hasher, throttle, sessions, CLOCK);

        // WHEN
        // THEN
        assertThatThrownBy(() -> auth.login("nobody@example.com", "pw", "10.0.0.1", "agent"))
                .isInstanceOf(ApiException.class)
                .satisfies(error ->
                        assertThat(((ApiException) error).code())
                                .isEqualTo(ErrorCode.UNAUTHENTICATED));
        verify(throttle).recordFailure(any());
        verify(sessions, never()).create(any(), any());
    }

    @Test
    void given_disabledUserWithCorrectPassword_when_login_then_rejected() {
        // GIVEN
        User user = new User("ada@example.com", "Ada", "hash", true);
        user.setStatus(UserStatus.DISABLED);
        when(users.findByEmail("ada@example.com")).thenReturn(Optional.of(user));
        when(hasher.matchesOrBurn("pw", "hash")).thenReturn(true);
        AuthService auth = new AuthService(users, hasher, throttle, sessions, CLOCK);

        // WHEN
        // THEN
        assertThatThrownBy(() -> auth.login("ada@example.com", "pw", "ip", "ua"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void given_failuresAtLimit_when_check_then_rateLimited() {
        // GIVEN
        LoginThrottleService service =
                new LoginThrottleService(throttles, TestProperties.defaults(), CLOCK);
        List<String> keys = service.keys("ada@example.com", "10.0.0.1");
        LoginThrottle account = new LoginThrottle(keys.getFirst(), NOW.minusSeconds(60));
        account.setFailures(5);
        when(throttles.findByThrottleKey(keys.getFirst())).thenReturn(Optional.of(account));

        // WHEN
        // THEN
        assertThatThrownBy(() -> service.check(keys))
                .satisfies(error ->
                        assertThat(((ApiException) error).code())
                                .isEqualTo(ErrorCode.RATE_LIMITED));
    }

    @Test
    void given_failuresFromExpiredWindow_when_check_then_allowed() {
        // GIVEN
        LoginThrottleService service =
                new LoginThrottleService(throttles, TestProperties.defaults(), CLOCK);
        List<String> keys = service.keys("ada@example.com", "10.0.0.1");
        LoginThrottle old = new LoginThrottle(keys.getFirst(), NOW.minus(Duration.ofHours(1)));
        old.setFailures(50);
        when(throttles.findByThrottleKey(any())).thenReturn(Optional.of(old));

        // WHEN
        service.check(keys);

        // THEN
        assertThat(keys)
                .allSatisfy(key ->
                        assertThat(key)
                                .doesNotContain("ada@example.com")
                                .doesNotContain("10.0.0.1"));
    }

    @Test
    void given_addressKey_when_checkingBelowFourfoldLimit_then_allowed() {
        // GIVEN
        LoginThrottleService service =
                new LoginThrottleService(throttles, TestProperties.defaults(), CLOCK);
        List<String> keys = service.keys("ada@example.com", "10.0.0.1");
        LoginThrottle address = new LoginThrottle(keys.get(1), NOW.minusSeconds(60));
        address.setFailures(19);
        when(throttles.findByThrottleKey(keys.getFirst())).thenReturn(Optional.empty());
        when(throttles.findByThrottleKey(keys.get(1))).thenReturn(Optional.of(address));

        // WHEN
        service.check(keys);

        // THEN
        assertThat(address.getFailures()).isEqualTo(19);
    }

    @Test
    void given_staleCounter_when_recordFailure_then_windowRestarts() {
        // GIVEN
        LoginThrottleService service =
                new LoginThrottleService(throttles, TestProperties.defaults(), CLOCK);
        LoginThrottle stale = new LoginThrottle("account:x", NOW.minus(Duration.ofHours(2)));
        stale.setFailures(4);
        when(throttles.lockByThrottleKey("account:x")).thenReturn(Optional.of(stale));

        // WHEN
        service.recordFailure(List.of("account:x"));

        // THEN
        assertThat(stale.getFailures()).isEqualTo(1);
        assertThat(stale.getWindowStartedAt()).isEqualTo(NOW);
    }

    @Test
    void given_newKey_when_recordFailure_then_counterIsCreated() {
        // GIVEN
        LoginThrottleService service =
                new LoginThrottleService(throttles, TestProperties.defaults(), CLOCK);
        when(throttles.lockByThrottleKey("ip:y")).thenReturn(Optional.empty());
        when(throttles.save(any(LoginThrottle.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        service.recordFailure(List.of("ip:y"));

        // THEN
        verify(throttles).save(any(LoginThrottle.class));
    }

    @Test
    void given_passwordHasher_when_hashing_then_argon2AndBurnPathReturnsFalse() {
        // GIVEN
        PasswordHasher real = new PasswordHasher();

        // WHEN
        String hash = real.hash("correct horse battery");

        // THEN
        assertThat(hash).startsWith("$argon2id$");
        assertThat(real.matches("correct horse battery", hash)).isTrue();
        assertThat(real.matches("wrong", hash)).isFalse();
        assertThat(real.matches("x", null)).isFalse();
        assertThat(real.matchesOrBurn("x", null)).isFalse();
        assertThat(real.matchesOrBurn("correct horse battery", hash)).isTrue();
    }
}
