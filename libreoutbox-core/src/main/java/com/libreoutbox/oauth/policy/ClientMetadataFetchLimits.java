// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.policy;

import com.libreoutbox.common.web.FixedWindowRateLimiter;
import com.libreoutbox.oauth.config.OAuthProperties;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Decides whether a client ID metadata document may be fetched now. A client id is untrusted input,
 * so fetches are limited per document (at most once per cooldown, which also throttles documents
 * that failed), per document host (so endless paths or client ids on one host share a budget) and
 * per signed-in user. Counters are per node and in memory, bounded like every {@link
 * FixedWindowRateLimiter}.
 */
@Component
public class ClientMetadataFetchLimits {
    private static final Duration HOUR = Duration.ofHours(1);
    private static final int MAX_TRACKED_KEYS = 10_000;

    private final FixedWindowRateLimiter documents;
    private final FixedWindowRateLimiter hosts;
    private final FixedWindowRateLimiter users;

    public ClientMetadataFetchLimits(OAuthProperties properties, Clock clock) {
        OAuthProperties.ClientMetadataDocuments settings = properties.clientMetadataDocuments();
        this.documents =
                new FixedWindowRateLimiter(1, settings.fetchCooldown(), MAX_TRACKED_KEYS, clock);
        this.hosts =
                new FixedWindowRateLimiter(
                        settings.fetchesPerHostPerHour(), HOUR, MAX_TRACKED_KEYS, clock);
        this.users =
                new FixedWindowRateLimiter(
                        settings.fetchesPerUserPerHour(), HOUR, MAX_TRACKED_KEYS, clock);
    }

    /** Counts a fetch of {@code clientId} for {@code userId}; false when a limit is reached. */
    public boolean tryAcquire(String clientId, UUID userId) {
        return documents.tryAcquire(clientId)
                && hosts.tryAcquire(host(clientId))
                && users.tryAcquire(userId.toString());
    }

    private static String host(String clientId) {
        String host = URI.create(clientId).getHost();

        return host == null ? "" : host.toLowerCase(Locale.ROOT);
    }
}
