// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.templates.engine.RendererApi;
import com.libreoutbox.templates.engine.RendererEndpoints;
import com.libreoutbox.templates.engine.RendererEndpoints.Endpoint;
import com.libreoutbox.templates.model.RendererVersion;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Pattern;

/**
 * The versions the renderer replicas run, without duplicates. Replicas that are unreachable, that
 * do not expose their version or that are older than the version endpoint are left out. Results are
 * reused for a minute, so readers never put load on the renderer.
 */
public class RendererVersionService {
    private static final Duration CACHE = Duration.ofMinutes(1);
    private static final Pattern VERSION = Pattern.compile("[0-9A-Za-z.+-]{1,64}");

    private final RendererApi api;
    private final RendererEndpoints endpoints;
    private final Clock clock;
    private List<String> cached = List.of();
    private Instant expiresAt = Instant.EPOCH;

    public RendererVersionService(RendererApi api, RendererEndpoints endpoints, Clock clock) {
        this.api = api;
        this.endpoints = endpoints;
        this.clock = clock;
    }

    public synchronized List<String> running() {
        Instant now = clock.instant();

        if (!now.isBefore(expiresAt)) {
            cached = ask(endpoints.all());
            expiresAt = now.plus(CACHE);
        }

        return cached;
    }

    /**
     * Asks every replica at the same time: one that does not answer costs one timeout, not many.
     */
    private List<String> ask(List<Endpoint> replicas) {
        List<Future<Optional<String>>> answers = new ArrayList<>(replicas.size());

        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Endpoint replica : replicas) {
                answers.add(threads.submit(() -> version(replica)));
            }
        }

        return answers.stream()
                .map(RendererVersionService::result)
                .flatMap(Optional::stream)
                .distinct()
                .sorted()
                .toList();
    }

    private Optional<String> version(Endpoint replica) {
        try {
            return Optional.ofNullable(api.version(replica.uris()))
                    .map(RendererVersion::version)
                    .filter(version -> VERSION.matcher(version).matches());
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    private static Optional<String> result(Future<Optional<String>> answer) {
        try {
            return answer.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            return Optional.empty();
        } catch (ExecutionException exception) {
            return Optional.empty();
        }
    }
}
