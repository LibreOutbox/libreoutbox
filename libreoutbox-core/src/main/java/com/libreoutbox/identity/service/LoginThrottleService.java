// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.identity.entity.LoginThrottle;
import com.libreoutbox.identity.repository.LoginThrottleRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Limits password guessing per account and per client address. An account allows {@code
 * maxLoginFailures} failures per window; an address allows four times as many, so one office behind
 * a NAT is not locked out by a single user. Keys are hashed so the table holds no emails.
 */
@Service
@RequiredArgsConstructor
public class LoginThrottleService {
    private static final int ADDRESS_MULTIPLIER = 4;
    private static final int SETUP_GLOBAL_MULTIPLIER = 20;
    private static final String SETUP_ADDRESS_PREFIX = "setup-ip:";
    private static final String SETUP_KEY = "setup";

    private final LoginThrottleRepository throttles;
    private final LibreOutboxProperties properties;
    private final Clock clock;

    public List<String> keys(String email, String clientAddress) {
        return List.of(accountKey(email), "ip:" + Hashes.sha256Hex(String.valueOf(clientAddress)));
    }

    /** The account key alone, for password checks of a signed-in user (password change). */
    public List<String> accountKeys(String email) {
        return List.of(accountKey(email));
    }

    /**
     * Keys for setup code guesses: per client address and one for the whole installation, so even
     * many addresses together get only a bounded number of guesses per window.
     */
    public List<String> setupKeys(String clientAddress) {
        return List.of(
                SETUP_ADDRESS_PREFIX + Hashes.sha256Hex(String.valueOf(clientAddress)), SETUP_KEY);
    }

    /** Fails with {@code RATE_LIMITED} while any key is over its limit. */
    @Transactional(readOnly = true)
    public void check(List<String> keys) {
        Instant windowStart = clock.instant().minus(properties.identity().loginFailureWindow());

        for (String key : keys) {
            int limit = limitOf(key);
            boolean blocked =
                    throttles
                            .findByThrottleKey(key)
                            .filter(throttle -> throttle.getWindowStartedAt().isAfter(windowStart))
                            .map(throttle -> throttle.getFailures() >= limit)
                            .orElse(false);

            if (blocked) {
                throw new ApiException(
                        ErrorCode.RATE_LIMITED, "Too many failed attempts. Try again later.");
            }
        }
    }

    /** Counts a failure; runs in its own transaction so it survives the failed login's rollback. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(List<String> keys) {
        Instant now = clock.instant();
        Instant windowStart = now.minus(properties.identity().loginFailureWindow());

        for (String key : keys) {
            LoginThrottle throttle =
                    throttles
                            .lockByThrottleKey(key)
                            .orElseGet(() -> throttles.save(new LoginThrottle(key, now)));

            if (!throttle.getWindowStartedAt().isAfter(windowStart)) {
                throttle.setWindowStartedAt(now);
                throttle.setFailures(0);
            }

            throttle.setFailures(throttle.getFailures() + 1);
        }
    }

    /**
     * Clears the account counter after a successful sign-in (the address counter keeps decaying).
     */
    @Transactional
    public void reset(String email) {
        throttles.findByThrottleKey(accountKey(email)).ifPresent(throttles::delete);
    }

    @Transactional
    public void deleteStale() {
        throttles.deleteStale(
                clock.instant().minus(properties.identity().loginFailureWindow().multipliedBy(2)));
    }

    private int limitOf(String key) {
        int base = properties.identity().maxLoginFailures();

        if (SETUP_KEY.equals(key)) {
            return base * SETUP_GLOBAL_MULTIPLIER;
        }

        return key.startsWith("ip:") ? base * ADDRESS_MULTIPLIER : base;
    }

    private static String accountKey(String email) {
        return "account:" + Hashes.sha256Hex(String.valueOf(email));
    }
}
