// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.service;

import com.libreoutbox.system.config.VersionProperties;
import com.libreoutbox.system.engine.ReleaseFeedApi;
import com.libreoutbox.system.model.LatestReleases;
import com.libreoutbox.system.model.Release;
import com.libreoutbox.system.model.ReleaseFeed;
import com.libreoutbox.system.model.SystemComponent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * The latest published releases, fetched on demand and kept in memory: at most once a day per node,
 * or once an hour while the list cannot be read. One caller refreshes at a time; the others, and
 * callers after a failure, get what was known before.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LatestReleaseService {
    private static final Duration REFRESH = Duration.ofDays(1);
    private static final Duration RETRY = Duration.ofHours(1);

    private final ReleaseFeedApi feed;
    private final VersionProperties properties;
    private final Clock clock;
    private final ReentrantLock refreshing = new ReentrantLock();
    private volatile LatestReleases latest = LatestReleases.NONE;
    private volatile Instant nextCheck = Instant.EPOCH;

    public LatestReleases latest() {
        if (!properties.enabled() || !properties.updateCheck()) {
            return LatestReleases.NONE;
        }

        if (isDue() && refreshing.tryLock()) {
            try {
                if (isDue()) {
                    refresh();
                }
            } finally {
                refreshing.unlock();
            }
        }

        return latest;
    }

    private boolean isDue() {
        return !clock.instant().isBefore(nextCheck);
    }

    private void refresh() {
        Instant now = clock.instant();

        try {
            latest = new LatestReleases(validReleases(feed.fetch()), now);
            nextCheck = now.plus(REFRESH);
        } catch (RuntimeException exception) {
            log.info(
                    "The latest LibreOutbox releases could not be fetched: {}",
                    exception.getClass().getSimpleName());
            nextCheck = now.plus(RETRY);
        }
    }

    private static Map<SystemComponent, Release> validReleases(ReleaseFeed feed) {
        if (feed == null || feed.components() == null) {
            throw new IllegalStateException("The release list has no components");
        }

        Map<SystemComponent, Release> releases = new EnumMap<>(SystemComponent.class);

        for (SystemComponent component : SystemComponent.values()) {
            Release release = feed.components().get(component.feedName());

            if (release != null && release.isValid()) {
                releases.put(component, release);
            }
        }

        return releases;
    }
}
