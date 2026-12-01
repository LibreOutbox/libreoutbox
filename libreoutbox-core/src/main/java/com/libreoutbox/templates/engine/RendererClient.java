// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.engine;

import com.libreoutbox.templates.config.RendererProperties;
import com.libreoutbox.templates.engine.RendererEndpoints.Endpoint;
import com.libreoutbox.templates.engine.RendererException.Kind;
import com.libreoutbox.templates.model.RendererRenderRequest;
import com.libreoutbox.templates.model.RendererRenderResponse;
import com.libreoutbox.templates.model.RendererValidateRequest;
import com.libreoutbox.templates.model.RendererValidation;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.RestClientException;

/**
 * Calls the renderer with bounded retries: each attempt goes to the next replica whose circuit
 * breaker is closed, connection failures, timeouts and server errors count against that replica,
 * and a busy replica ({@code 503}, {@code Retry-After}) is skipped without opening its circuit.
 * Answers that concern the request itself (invalid template, batch limits, refused request) are
 * returned at once. Never logs template source or render data, only replicas and error codes.
 *
 * <p>Metric {@code libreoutbox.renderer.calls} (timer; {@code operation}, {@code outcome}); every
 * HTTP attempt is also observed by the HTTP client ({@code http.client.requests}, traced with W3C
 * {@code traceparent} propagation).
 */
@Slf4j
public class RendererClient {
    static final String UNREACHABLE = "RENDERER_UNREACHABLE";
    static final String CIRCUIT_OPEN = "RENDERER_CIRCUIT_OPEN";

    /** Waits between attempts; replaceable in tests. */
    @FunctionalInterface
    public interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    private final RendererApi validateApi;
    private final RendererApi renderApi;
    private final RendererEndpoints endpoints;
    private final RendererProperties properties;
    private final Sleeper sleeper;
    private final MeterRegistry meters;

    public RendererClient(
            RendererApi validateApi,
            RendererApi renderApi,
            RendererEndpoints endpoints,
            RendererProperties properties,
            Sleeper sleeper,
            MeterRegistry meters) {
        this.validateApi = validateApi;
        this.renderApi = renderApi;
        this.endpoints = endpoints;
        this.properties = properties;
        this.sleeper = sleeper;
        this.meters = meters;
    }

    /** Validates a template; fails with {@link RendererException} when no answer was usable. */
    public RendererValidation validate(RendererValidateRequest request) {
        return call("validate", endpoint -> validateApi.validate(endpoint.uris(), request));
    }

    /** Renders one batch; fails with {@link RendererException} when no item was rendered. */
    public RendererRenderResponse render(RendererRenderRequest request) {
        return call("render", endpoint -> renderApi.render(endpoint.uris(), request));
    }

    private <T> T call(String operation, Function<Endpoint, T> call) {
        Timer.Sample sample = Timer.start(meters);
        String outcome = "success";

        try {
            return attempt(call);
        } catch (RendererException exception) {
            outcome = exception.kind().name().toLowerCase(Locale.ROOT);

            throw exception;
        } finally {
            sample.stop(
                    Timer.builder("libreoutbox.renderer.calls")
                            .description("Calls to the renderer service, including retries")
                            .tag("operation", operation)
                            .tag("outcome", outcome)
                            .register(meters));
        }
    }

    private <T> T attempt(Function<Endpoint, T> call) {
        List<Endpoint> rotation = endpoints.rotation();
        RendererException last = null;

        for (int attempt = 0; attempt < properties.maxAttempts(); attempt++) {
            if (attempt > 0) {
                pause(attempt, last, rotation.size());
            }

            Endpoint endpoint = available(rotation, attempt);

            if (endpoint == null) {
                throw circuitOpen(rotation);
            }

            try {
                T result = call.apply(endpoint);
                endpoint.breaker().onSuccess();

                return result;
            } catch (RendererException exception) {
                last = classify(endpoint, exception);
            } catch (RestClientException exception) {
                endpoint.breaker().onFailure();
                log.warn(
                        "Renderer replica {} failed: {}",
                        endpoint.baseUrl(),
                        exception.getClass().getSimpleName());
                last =
                        new RendererException(
                                Kind.UNAVAILABLE, UNREACHABLE, "The renderer did not answer.");
            }
        }

        throw last;
    }

    /** Updates the replica's circuit; rethrows answers that another replica would repeat. */
    private RendererException classify(Endpoint endpoint, RendererException exception) {
        if (exception.status() == 503) {
            endpoint.breaker().release();
            log.info("Renderer replica {} is busy ({})", endpoint.baseUrl(), exception.code());

            return exception;
        }

        if (exception.kind() == Kind.UNAVAILABLE) {
            endpoint.breaker().onFailure();
            log.warn("Renderer replica {} failed with {}", endpoint.baseUrl(), exception.code());

            return exception;
        }

        endpoint.breaker().onSuccess();

        throw exception;
    }

    /** The first replica from the attempt's position in the rotation that accepts a call. */
    private static Endpoint available(List<Endpoint> rotation, int attempt) {
        for (int offset = 0; offset < rotation.size(); offset++) {
            Endpoint endpoint = rotation.get((attempt + offset) % rotation.size());

            if (endpoint.breaker().tryAcquire()) {
                return endpoint;
            }
        }

        return null;
    }

    /**
     * Backs off before the next attempt: exponentially with jitter when another replica is tried,
     * or for the busy replica's {@code Retry-After} when there is only one (giving up when that is
     * longer than {@code maxRetryAfter}).
     */
    private void pause(int attempt, RendererException last, int replicas) {
        Duration delay = backoff(attempt);
        Duration retryAfter = last == null ? null : last.retryAfter();

        if (replicas == 1 && retryAfter != null) {
            if (retryAfter.compareTo(properties.maxRetryAfter()) > 0) {
                throw last;
            }

            delay = retryAfter.compareTo(delay) > 0 ? retryAfter : delay;
        }

        try {
            sleeper.sleep(delay);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();

            throw new RendererException(Kind.UNAVAILABLE, UNREACHABLE, "Interrupted.");
        }
    }

    private Duration backoff(int attempt) {
        long base = properties.retryBackoff().toMillis() << Math.min(attempt - 1, 10);
        long jitter = base == 0 ? 0 : ThreadLocalRandom.current().nextLong(base / 2 + 1);

        return Duration.ofMillis(base + jitter);
    }

    private static RendererException circuitOpen(List<Endpoint> rotation) {
        Duration retryAfter =
                rotation.stream()
                        .map(endpoint -> endpoint.breaker().remainingOpen())
                        .min(Duration::compareTo)
                        .orElse(Duration.ZERO);

        return new RendererException(
                Kind.UNAVAILABLE,
                0,
                CIRCUIT_OPEN,
                "Every renderer replica is failing; calls are paused.",
                retryAfter,
                null);
    }
}
