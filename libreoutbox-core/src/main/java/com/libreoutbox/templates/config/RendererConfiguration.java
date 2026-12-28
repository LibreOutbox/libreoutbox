// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.config;

import com.libreoutbox.templates.engine.BatchRenderer;
import com.libreoutbox.templates.engine.CircuitBreaker;
import com.libreoutbox.templates.engine.RendererApi;
import com.libreoutbox.templates.engine.RendererApiFactory;
import com.libreoutbox.templates.engine.RendererClient;
import com.libreoutbox.templates.engine.RendererEndpoints;
import com.libreoutbox.templates.engine.RendererHealthIndicator;
import com.libreoutbox.templates.service.RendererVersionService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.net.InetAddress;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The renderer service client: replicas, HTTP clients (one connection pool for validation and
 * rendering, separate ones for health and version requests), retries, batching and health.
 */
@Configuration(proxyBeanMethods = false)
public class RendererConfiguration {
    /** Health and version requests must answer quickly. */
    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(2);

    @Bean
    RendererEndpoints rendererEndpoints(RendererProperties properties, Clock clock) {
        return new RendererEndpoints(
                properties.url(),
                properties.dnsRefresh(),
                clock,
                InetAddress::getAllByName,
                url ->
                        new CircuitBreaker(
                                properties.circuitFailureThreshold(),
                                properties.circuitOpenDuration(),
                                clock));
    }

    @Bean
    RendererClient rendererClient(
            RendererProperties properties,
            RendererEndpoints endpoints,
            ObjectProvider<ObservationRegistry> observations,
            MeterRegistry meters) {
        ObservationRegistry registry = observations.getIfAvailable(() -> ObservationRegistry.NOOP);
        HttpClient http = RendererApiFactory.httpClient(properties.connectTimeout());
        RendererApi validate =
                RendererApiFactory.create(
                        http, properties.validateTimeout(), properties.authorization(), registry);
        RendererApi render =
                RendererApiFactory.create(
                        http, properties.renderTimeout(), properties.authorization(), registry);

        return new RendererClient(
                validate,
                render,
                endpoints,
                properties,
                duration -> Thread.sleep(duration),
                meters);
    }

    @Bean
    BatchRenderer batchRenderer(
            RendererClient rendererClient, RendererProperties properties, MeterRegistry meters) {
        return new BatchRenderer(
                rendererClient, properties.batchSize(), properties.maxRequestBytes(), meters);
    }

    @Bean
    RendererHealthIndicator rendererHealthIndicator(
            RendererProperties properties, RendererEndpoints endpoints, Clock clock) {
        return new RendererHealthIndicator(
                probeApi(properties), endpoints, clock, properties.healthCacheDuration());
    }

    @Bean
    RendererVersionService rendererVersionService(
            RendererProperties properties, RendererEndpoints endpoints, Clock clock) {
        return new RendererVersionService(probeApi(properties), endpoints, clock);
    }

    private static RendererApi probeApi(RendererProperties properties) {
        return RendererApiFactory.create(
                RendererApiFactory.httpClient(properties.connectTimeout()),
                PROBE_TIMEOUT,
                properties.authorization(),
                ObservationRegistry.NOOP);
    }
}
