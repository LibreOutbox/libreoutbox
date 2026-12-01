// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.security;

import com.libreoutbox.common.web.FixedWindowRateLimiter;
import com.libreoutbox.oauth.config.OAuthProperties;
import com.libreoutbox.oauth.model.OAuthError;
import com.libreoutbox.oauth.model.OAuthException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import org.springframework.stereotype.Component;

/**
 * Per-node limits of the public OAuth endpoints by client address (set {@code
 * server.forward-headers-strategy=native} behind a proxy so the address is the client's).
 */
@Component
public class OAuthRateLimits {
    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int MAX_KEYS = 100_000;

    private final FixedWindowRateLimiter tokens;
    private final FixedWindowRateLimiter authorizations;

    public OAuthRateLimits(OAuthProperties properties, Clock clock) {
        OAuthProperties.RateLimits limits = properties.rateLimits();
        this.tokens =
                new FixedWindowRateLimiter(
                        limits.tokenRequestsPerMinute(), WINDOW, MAX_KEYS, clock);
        this.authorizations =
                new FixedWindowRateLimiter(
                        limits.authorizationRequestsPerMinute(), WINDOW, MAX_KEYS, clock);
    }

    public void checkToken(HttpServletRequest request) {
        check(tokens, request);
    }

    public void checkAuthorization(HttpServletRequest request) {
        check(authorizations, request);
    }

    private static void check(FixedWindowRateLimiter limiter, HttpServletRequest request) {
        if (!limiter.tryAcquire(request.getRemoteAddr())) {
            throw new OAuthException(
                    OAuthError.TEMPORARILY_UNAVAILABLE, "Too many requests; try again later.");
        }
    }
}
