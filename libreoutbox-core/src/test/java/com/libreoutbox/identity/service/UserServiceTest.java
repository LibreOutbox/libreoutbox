// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {
    private static final UUID USER = UUID.randomUUID();
    private static final String EMAIL = "ada@example.com";
    private static final List<String> KEYS = List.of("account:key");

    @Mock private UserRepository users;
    @Mock private PasswordHasher hasher;
    @Mock private LoginThrottleService throttle;

    private UserService service() {
        return new UserService(users, hasher, throttle);
    }

    @Test
    void given_wrongCurrentPassword_when_changePassword_then_failureIsRecordedAndFieldError() {
        // GIVEN
        User user = new User(EMAIL, "Ada", "hash", true);
        when(users.findById(USER)).thenReturn(Optional.of(user));
        when(throttle.accountKeys(EMAIL)).thenReturn(KEYS);
        when(hasher.matches("wrong", "hash")).thenReturn(false);

        // WHEN
        // THEN
        assertThatThrownBy(() -> service().changePassword(USER, "wrong", "a-new-passphrase"))
                .isInstanceOf(ApiException.class);
        verify(throttle).recordFailure(KEYS);
        verify(hasher, never()).hash(any());
    }

    @Test
    void given_throttledAccount_when_changePassword_then_rateLimitedWithoutCheckingPassword() {
        // GIVEN
        User user = new User(EMAIL, "Ada", "hash", true);
        when(users.findById(USER)).thenReturn(Optional.of(user));
        when(throttle.accountKeys(EMAIL)).thenReturn(KEYS);
        doThrow(new ApiException(ErrorCode.RATE_LIMITED, "Too many failed attempts."))
                .when(throttle)
                .check(KEYS);

        // WHEN
        // THEN
        assertThatThrownBy(() -> service().changePassword(USER, "hash", "a-new-passphrase"))
                .isInstanceOf(ApiException.class)
                .satisfies(error ->
                        assertThat(((ApiException) error).code())
                                .isEqualTo(ErrorCode.RATE_LIMITED));
        verify(hasher, never()).matches(any(), any());
    }

    @Test
    void given_correctCurrentPassword_when_changePassword_then_newHashIsStoredAndCounterReset() {
        // GIVEN
        User user = new User(EMAIL, "Ada", "hash", true);
        when(users.findById(USER)).thenReturn(Optional.of(user));
        when(throttle.accountKeys(EMAIL)).thenReturn(KEYS);
        when(hasher.matches("current", "hash")).thenReturn(true);
        when(hasher.hash("a-new-passphrase")).thenReturn("new-hash");

        // WHEN
        service().changePassword(USER, "current", "a-new-passphrase");

        // THEN
        assertThat(user.getPasswordHash()).isEqualTo("new-hash");
        verify(throttle).reset(EMAIL);
        verify(throttle, never()).recordFailure(any());
    }
}
