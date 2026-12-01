// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.messaging.model.LaneBatch;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * The delivery consumer of a {@code worker} node. A claim loop keeps up to {@code concurrency} lane
 * batches in flight: whenever capacity is free it claims batches ({@link DeliveryClaims}) and hands
 * each to a worker thread ({@link DeliveryBatchProcessor}); when nothing is due it waits {@code
 * poll-interval}. Several nodes run side by side; claims skip rows locked by others.
 *
 * <p>Graceful drain: on shutdown the loop stops claiming, batches that have not reached the
 * provider release their entries, and in-flight sends get {@code drain-timeout} to finish; anything
 * still claimed afterwards is reclaimed when its lease ends. Nothing runs when {@code
 * libreoutbox.delivery.enabled} is false; tests call {@link #processQueueOnce()}.
 */
@Slf4j
@Component
@ConditionalOnNodeRole(NodeRole.WORKER)
public class DeliveryWorker implements SmartLifecycle {
    private final DeliveryClaims claims;
    private final DeliveryBatchProcessor processor;
    private final boolean enabled;
    private final int concurrency;
    private final int lanesPerClaim;
    private final Duration pollInterval;
    private final Duration drainTimeout;
    private final Semaphore capacity;
    private volatile CountDownLatch stopSignal = new CountDownLatch(0);
    private volatile boolean running;
    private volatile boolean stopping;
    private ExecutorService executor;
    private Thread loop;

    public DeliveryWorker(
            DeliveryClaims claims,
            DeliveryBatchProcessor processor,
            LibreOutboxProperties properties) {
        this.claims = claims;
        this.processor = processor;
        this.enabled = properties.delivery().enabled();
        this.concurrency = properties.delivery().concurrency();
        this.lanesPerClaim = properties.delivery().lanesPerClaim();
        this.pollInterval = properties.delivery().pollInterval();
        this.drainTimeout = properties.delivery().drainTimeout();
        this.capacity = new Semaphore(concurrency);
    }

    /**
     * Claims once and processes the claimed batches synchronously.
     *
     * @return the number of claimed messages (0 when nothing was due)
     */
    public int processQueueOnce() {
        List<LaneBatch> batches = claims.claim(lanesPerClaim);
        batches.forEach(batch -> processSafely(batch));

        return batches.stream().mapToInt(batch -> batch.entries().size()).sum();
    }

    @Override
    public boolean isAutoStartup() {
        return enabled;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }

        stopping = false;
        running = true;
        stopSignal = new CountDownLatch(1);
        executor =
                Executors.newFixedThreadPool(
                        concurrency,
                        Thread.ofPlatform()
                                .name("libreoutbox-delivery-", 0)
                                .daemon(true)
                                .factory());
        loop =
                Thread.ofPlatform()
                        .name("libreoutbox-delivery-claims")
                        .daemon(true)
                        .start(this::claimLoop);
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }

        stopping = true;
        running = false;

        stopSignal.countDown();

        try {
            // The claim loop may still hand a batch to the executor, so it stops first.
            loop.join(drainTimeout.toMillis());
            executor.shutdown();

            if (!executor.awaitTermination(drainTimeout.toMillis(), TimeUnit.MILLISECONDS)) {
                log.warn(
                        "Delivery batches still in flight after the drain timeout; their leases will expire");
                executor.shutdownNow();
            }
        } catch (InterruptedException exception) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void claimLoop() {
        while (running) {
            try {
                if (claimAvailable() == 0) {
                    pause();
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();

                return;
            } catch (RuntimeException exception) {
                log.warn("Delivery claim failed: {}", exception.getClass().getName());
                pauseQuietly();
            }
        }
    }

    /** Claims as many batches as there is free capacity; returns how many were claimed. */
    private int claimAvailable() throws InterruptedException {
        capacity.acquire();
        int permits = 1 + capacity.drainPermits();
        int wanted = Math.min(permits, lanesPerClaim);
        capacity.release(permits - wanted);
        List<LaneBatch> batches;

        try {
            batches = running ? claims.claim(wanted) : List.of();
        } catch (RuntimeException exception) {
            capacity.release(wanted);

            throw exception;
        }

        capacity.release(wanted - batches.size());
        batches.forEach(batch ->
                executor.execute(() -> {
                    try {
                        processSafely(batch);
                    } finally {
                        capacity.release();
                    }
                }));

        return batches.size();
    }

    private void processSafely(LaneBatch batch) {
        try {
            processor.process(batch, () -> stopping);
        } catch (RuntimeException exception) {
            // The lease expires and the batch is claimed again; never let one batch stop the loop.
            log.warn(
                    "Delivery batch of provider {} failed: {}",
                    batch.providerId(),
                    exception.getClass().getName());
        }
    }

    /** Waits for the poll interval, or less when the worker stops. */
    private void pause() throws InterruptedException {
        boolean stopped = stopSignal.await(pollInterval.toMillis(), TimeUnit.MILLISECONDS);

        if (stopped) {
            running = false;
        }
    }

    private void pauseQuietly() {
        try {
            pause();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
