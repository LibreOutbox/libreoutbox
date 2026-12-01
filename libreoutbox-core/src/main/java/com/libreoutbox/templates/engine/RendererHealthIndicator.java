// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import com.libreoutbox.templates.engine.RendererEndpoints.Endpoint;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/**
 * The {@code renderer} health component: UP while at least one replica reports ready, with the
 * number of replicas, ready replicas and open circuits. Results are reused for {@code cacheFor}, so
 * health scrapes never put load on the renderer. It is not part of the readiness group: an
 * unavailable renderer delays template saves, previews and sending, but the API keeps accepting
 * messages.
 */
public class RendererHealthIndicator implements HealthIndicator {
    private final RendererApi api;
    private final RendererEndpoints endpoints;
    private final Clock clock;
    private final Duration cacheFor;
    private Health cached;
    private Instant checkedAt = Instant.EPOCH;

    public RendererHealthIndicator(
            RendererApi api, RendererEndpoints endpoints, Clock clock, Duration cacheFor) {
        this.api = api;
        this.endpoints = endpoints;
        this.clock = clock;
        this.cacheFor = cacheFor;
    }

    @Override
    public synchronized Health health() {
        Instant now = clock.instant();

        if (cached == null || !now.isBefore(checkedAt.plus(cacheFor))) {
            cached = check();
            checkedAt = now;
        }

        return cached;
    }

    private Health check() {
        List<Endpoint> replicas = endpoints.all();
        long ready = replicas.stream().filter(this::ready).count();
        long open =
                replicas.stream()
                        .filter(replica -> replica.breaker().state() == CircuitBreaker.State.OPEN)
                        .count();
        Health.Builder health = ready > 0 ? Health.up() : Health.down();

        return health.withDetail("replicas", replicas.size())
                .withDetail("ready", ready)
                .withDetail("openCircuits", open)
                .build();
    }

    private boolean ready(Endpoint replica) {
        try {
            api.ready(replica.uris());

            return true;
        } catch (RuntimeException exception) {
            return false;
        }
    }
}
