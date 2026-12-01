// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;

/**
 * Adds {@code libreoutbox-defaults.yml} as the property source with the lowest precedence, so the
 * server and every application embedding LibreOutbox core share the same defaults (path layout,
 * logging, observability) while any of them can still override each value.
 *
 * <p>It also switches OTLP metrics export on when an OTLP endpoint is configured. Traces and logs
 * are only exported when an endpoint exists, but Micrometer's OTLP registry would otherwise push to
 * {@code localhost:4318} on every installation; this way one standard variable ({@code
 * OTEL_EXPORTER_OTLP_ENDPOINT}) enables all three signals and local runs export nothing.
 */
public class LibreOutboxDefaultsPostProcessor implements EnvironmentPostProcessor {
    static final String RESOURCE = "libreoutbox-defaults.yml";
    static final String METRICS_EXPORT_ENABLED = "management.otlp.metrics.export.enabled";
    static final String MCP_SERVER_ENABLED = "spring.ai.mcp.server.enabled";

    /** Settings that name an OTLP endpoint for metrics, directly or for every signal. */
    static final List<String> OTLP_ENDPOINT_SETTINGS =
            List.of(
                    "OTEL_EXPORTER_OTLP_ENDPOINT",
                    "OTEL_EXPORTER_OTLP_METRICS_ENDPOINT",
                    "management.opentelemetry.otlp.endpoint",
                    "management.otlp.metrics.export.url");

    @Override
    public void postProcessEnvironment(
            ConfigurableEnvironment environment, SpringApplication application) {
        if (hasOtlpEndpoint(environment)) {
            environment
                    .getPropertySources()
                    .addLast(
                            new MapPropertySource(
                                    "libreoutbox-otlp-metrics",
                                    Map.of(METRICS_EXPORT_ENABLED, "true")));
        }

        if (!mcpServed(environment)) {
            environment
                    .getPropertySources()
                    .addFirst(
                            new MapPropertySource(
                                    "libreoutbox-mcp-disabled",
                                    Map.of(MCP_SERVER_ENABLED, "false")));
        }

        Resource resource = new ClassPathResource(RESOURCE, getClass().getClassLoader());

        for (PropertySource<?> source : load(resource)) {
            environment.getPropertySources().addLast(source);
        }
    }

    /**
     * Whether this node serves MCP: Spring AI's MCP server is auto-configured independently of
     * LibreOutbox's node roles, so it is switched off explicitly on nodes without the {@code api}
     * role (whose security chain lets {@code /api/**} through to answer 404) and when {@code
     * libreoutbox.mcp.enabled} is false.
     */
    static boolean mcpServed(ConfigurableEnvironment environment) {
        Binder binder = Binder.get(environment);
        boolean enabled = binder.bind("libreoutbox.mcp.enabled", Boolean.class).orElse(true);
        Set<String> roles =
                binder.bind("libreoutbox.roles", Bindable.setOf(String.class))
                        .orElse(Set.of("api"));

        return enabled && roles.stream().anyMatch(role -> role.trim().equalsIgnoreCase("api"));
    }

    static boolean hasOtlpEndpoint(ConfigurableEnvironment environment) {
        return OTLP_ENDPOINT_SETTINGS.stream()
                .map(environment::getProperty)
                .anyMatch(value -> value != null && !value.isBlank());
    }

    private static Iterable<PropertySource<?>> load(Resource resource) {
        try {
            return new YamlPropertySourceLoader().load("libreoutbox-defaults", resource);
        } catch (IOException exception) {
            throw new UncheckedIOException("Cannot read " + RESOURCE, exception);
        }
    }
}
