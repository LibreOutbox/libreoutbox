// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.messaging.entity.DeliveryLane;
import com.libreoutbox.messaging.repository.DeliveryLaneRepository;
import com.libreoutbox.providers.model.ProviderRoute;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Keeps the lane of a provider due when messages are queued for it. A lane is created on the first
 * message of its provider (in its own transaction, so a concurrent creation never fails the
 * enqueueing transaction) and woken afterwards with a conditional update that does not touch lanes
 * that are already due.
 */
@Component
public class DeliveryLanes {
    /** Bound of the per-node lane cache (one entry per provider). */
    static final int MAX_KNOWN_LANES = 10_000;

    private final DeliveryLaneRepository lanes;
    private final Clock clock;
    private final TransactionTemplate isolated;
    private final int defaultRate;
    private final Map<UUID, Integer> knownRates = new ConcurrentHashMap<>();

    public DeliveryLanes(
            DeliveryLaneRepository lanes,
            Clock clock,
            PlatformTransactionManager transactionManager,
            LibreOutboxProperties properties) {
        this.lanes = lanes;
        this.clock = clock;
        this.isolated = new TransactionTemplate(transactionManager);
        this.isolated.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.defaultRate = properties.delivery().defaultSendsPerSecond();
    }

    /**
     * Makes the provider's lane due at {@code at}, creating the lane when needed. Lanes are never
     * deleted, so a lane this node has seen exists for good and the rate it last applied is
     * remembered: a message accepted for a busy lane costs one conditional update instead of three
     * statements.
     */
    public void wake(UUID workspaceId, ProviderRoute route, Instant at) {
        int rate = rate(route);
        boolean woken = lanes.wake(route.id(), at) > 0;

        if (woken || knownRates.containsKey(route.id()) || lanes.existsById(route.id())) {
            applyRate(route.id(), rate);

            return;
        }

        try {
            isolated.executeWithoutResult(status ->
                    lanes.saveAndFlush(
                            new DeliveryLane(
                                    route.id(), workspaceId, rate(route), clock.instant())));
        } catch (DataIntegrityViolationException exception) {
            // Created concurrently; it is due already.
            lanes.wake(route.id(), at);
        }
    }

    private void applyRate(UUID providerId, int rate) {
        Integer known = knownRates.get(providerId);

        if (known == null || known != rate) {
            lanes.changeRate(providerId, rate);
            afterCommit(() -> remember(providerId, rate));
        }
    }

    /** Remembers only what committed: a rolled-back rate change must be applied again. */
    private static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();

            return;
        }

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        action.run();
                    }
                });
    }

    private void remember(UUID providerId, int rate) {
        if (knownRates.size() >= MAX_KNOWN_LANES) {
            knownRates.clear();
        }

        knownRates.put(providerId, rate);
    }

    /** The send rate of a provider: its own limit or the server default. */
    public int rate(ProviderRoute route) {
        return route.maxSendsPerSecond() == null ? defaultRate : route.maxSendsPerSecond();
    }
}
