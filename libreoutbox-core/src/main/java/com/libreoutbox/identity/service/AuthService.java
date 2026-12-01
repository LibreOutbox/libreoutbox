// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.validation.EmailAddresses;
import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.repository.UserRepository;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Password sign-in. Failures always produce the same message and take similar time whether or not
 * the account exists, and are throttled per account and per client address.
 */
@Service
@RequiredArgsConstructor
public class AuthService {
    private static final String INVALID_CREDENTIALS = "The email or password is incorrect.";

    private final UserRepository users;
    private final PasswordHasher passwordHasher;
    private final LoginThrottleService throttle;
    private final SessionService sessions;
    private final Clock clock;

    /** Returns the signed-in user and a new raw session token. */
    @Transactional
    public SignedIn login(String email, String password, String clientAddress, String userAgent) {
        String normalized = EmailAddresses.normalize(email);
        List<String> keys = throttle.keys(normalized, clientAddress);
        throttle.check(keys);

        Optional<User> user = users.findByEmail(normalized);
        boolean valid =
                passwordHasher.matchesOrBurn(
                        password, user.map(User::getPasswordHash).orElse(null));

        if (!valid || !user.get().isActive()) {
            throttle.recordFailure(keys);

            throw new ApiException(ErrorCode.UNAUTHENTICATED, INVALID_CREDENTIALS);
        }

        throttle.reset(normalized);
        user.get().setLastLoginAt(clock.instant());

        return new SignedIn(user.get(), sessions.create(user.get().getId(), userAgent));
    }

    /** A successful sign-in. */
    public record SignedIn(User user, String sessionToken) {}
}
