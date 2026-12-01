// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.messaging.repository.DeliveryQueueRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Queue metrics for autoscaling worker replicas (for example with KEDA's Prometheus scaler): {@code
 * libreoutbox.delivery.queue.depth} (messages due and not claimed) and {@code
 * libreoutbox.delivery.queue.oldest.age} (seconds the oldest unclaimed message has been due). They
 * are sampled at most every {@link #SAMPLE_INTERVAL} on scrape, so scrapers never put load on the
 * database; every worker node reports the same cluster-wide values.
 */
@Component
@ConditionalOnNodeRole(NodeRole.WORKER)
public final class DeliveryQueueMetrics {
    static final Duration SAMPLE_INTERVAL = Duration.ofSeconds(15);

    private final DeliveryQueueRepository queue;
    private final Clock clock;
    private final TransactionTemplate readOnly;
    private Instant sampledAt = Instant.EPOCH;
    private long depth;
    private double oldestAgeSeconds;

    public DeliveryQueueMetrics(
            DeliveryQueueRepository queue,
            Clock clock,
            PlatformTransactionManager transactionManager,
            MeterRegistry registry) {
        this.queue = queue;
        this.clock = clock;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        Gauge.builder("libreoutbox.delivery.queue.depth", this, metrics -> metrics.sample().depth)
                .description("Messages due for delivery and not claimed by a worker")
                .register(registry);
        Gauge.builder(
                        "libreoutbox.delivery.queue.oldest.age",
                        this,
                        metrics -> metrics.sample().oldestAgeSeconds)
                .description("Seconds the oldest unclaimed message has been due")
                .baseUnit("seconds")
                .register(registry);
    }

    synchronized DeliveryQueueMetrics sample() {
        Instant now = clock.instant();

        if (now.isBefore(sampledAt.plus(SAMPLE_INTERVAL))) {
            return this;
        }

        sampledAt = now;
        readOnly.executeWithoutResult(status -> {
            depth = queue.countByAvailableAtLessThanEqualAndClaimTokenIsNull(now);
            oldestAgeSeconds =
                    queue.findOldestUnclaimed()
                            .filter(oldest -> oldest.isBefore(now))
                            .map(oldest -> Duration.between(oldest, now).toMillis() / 1000.0)
                            .orElse(0.0);
        });

        return this;
    }
}
