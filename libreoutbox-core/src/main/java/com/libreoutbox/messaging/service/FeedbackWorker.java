// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.NodeRole;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * The feedback consumer of a {@code worker} node: applies stored provider events batch after batch
 * and waits {@code libreoutbox.delivery.poll-interval} when none is due. Stops between batches on
 * shutdown. Nothing runs when {@code libreoutbox.delivery.enabled} is false; tests call {@link
 * #processOnce()}.
 */
@Slf4j
@Component
@ConditionalOnNodeRole(NodeRole.WORKER)
public class FeedbackWorker implements SmartLifecycle {
    private final FeedbackProcessor processor;
    private final boolean enabled;
    private final Duration pollInterval;
    private volatile boolean running;
    private volatile CountDownLatch stopSignal = new CountDownLatch(0);
    private Thread loop;

    public FeedbackWorker(FeedbackProcessor processor, LibreOutboxProperties properties) {
        this.processor = processor;
        this.enabled = properties.delivery().enabled();
        this.pollInterval = properties.delivery().pollInterval();
    }

    /** Applies one batch synchronously; returns the number of processed events. */
    public int processOnce() {
        return processor.processBatch();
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

        running = true;
        stopSignal = new CountDownLatch(1);
        loop = Thread.ofPlatform().name("libreoutbox-feedback").daemon(true).start(this::run);
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }

        running = false;
        stopSignal.countDown();

        try {
            loop.join(pollInterval.multipliedBy(10).toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void run() {
        while (running) {
            int processed = 0;

            try {
                processed = processOnce();
            } catch (RuntimeException exception) {
                log.warn("Feedback processing failed: {}", exception.getClass().getName());
            }

            if (processed == 0 && pause()) {
                return;
            }
        }
    }

    /** Waits for the poll interval; returns whether the worker stopped meanwhile. */
    private boolean pause() {
        try {
            return stopSignal.await(pollInterval.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            return true;
        }
    }
}
