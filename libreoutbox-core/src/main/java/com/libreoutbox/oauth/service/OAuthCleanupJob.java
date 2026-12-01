// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import com.libreoutbox.common.scheduling.PeriodicJob;
import com.libreoutbox.oauth.repository.OAuthAccessTokenRepository;
import com.libreoutbox.oauth.repository.OAuthAuthorizationRequestRepository;
import com.libreoutbox.oauth.repository.OAuthRefreshTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hourly cleanup of the authorization server's tables: expired authorization requests, expired
 * access tokens, expired and long-used refresh tokens, grants that ended a month ago and stored
 * clients that never obtained a grant. Used refresh tokens are kept for a day so that their reuse
 * is still detected.
 */
@Component
@RequiredArgsConstructor
public class OAuthCleanupJob implements PeriodicJob {
    private static final Duration REQUEST_RETENTION = Duration.ofDays(1);
    private static final Duration USED_TOKEN_RETENTION = Duration.ofDays(1);

    private final OAuthAuthorizationRequestRepository requests;
    private final OAuthRefreshTokenRepository refreshTokens;
    private final OAuthAccessTokenRepository accessTokens;
    private final GrantService grants;
    private final OAuthClientService clients;
    private final Clock clock;

    @Override
    public String name() {
        return "oauth.cleanup";
    }

    @Override
    public Duration interval() {
        return Duration.ofHours(1);
    }

    @Override
    @Transactional
    public void run() {
        Instant now = clock.instant();
        requests.deleteExpired(now.minus(REQUEST_RETENTION));
        refreshTokens.deleteStale(now, now.minus(USED_TOKEN_RETENTION));
        accessTokens.deleteExpired(now);
        grants.deleteEnded();
        clients.deleteUnused();
    }
}
