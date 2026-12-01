// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

class LibreOutboxDefaultsPostProcessorTest {
    private final LibreOutboxDefaultsPostProcessor processor =
            new LibreOutboxDefaultsPostProcessor();

    @Test
    void given_noConfiguration_when_postProcessing_then_defaultsApplyAndNothingIsExported() {
        // GIVEN
        StandardEnvironment environment = new StandardEnvironment();

        // WHEN
        processor.postProcessEnvironment(environment, new SpringApplication());

        // THEN
        assertThat(environment.getProperty("management.endpoints.web.base-path"))
                .isEqualTo("/internal");
        assertThat(environment.getProperty("springdoc.api-docs.path"))
                .isEqualTo("/internal/openapi");
        assertThat(environment.getProperty("spring.jpa.properties.hibernate.default_schema"))
                .isEqualTo("libreoutbox");
        assertThat(environment.getProperty("logbook.strategy")).isEqualTo("without-body");
        assertThat(environment.getProperty(LibreOutboxDefaultsPostProcessor.METRICS_EXPORT_ENABLED))
                .isEqualTo("false");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "OTEL_EXPORTER_OTLP_ENDPOINT",
                "OTEL_EXPORTER_OTLP_METRICS_ENDPOINT",
                "management.opentelemetry.otlp.endpoint",
                "management.otlp.metrics.export.url"
            })
    void given_otlpEndpoint_when_postProcessing_then_metricsExportIsEnabled(String setting) {
        // GIVEN
        StandardEnvironment environment = environmentWith(setting, "https://otel.example.com");

        // WHEN
        processor.postProcessEnvironment(environment, new SpringApplication());

        // THEN
        assertThat(environment.getProperty(LibreOutboxDefaultsPostProcessor.METRICS_EXPORT_ENABLED))
                .isEqualTo("true");
    }

    @Test
    void given_explicitOverride_when_postProcessing_then_applicationConfigurationWins() {
        // GIVEN
        StandardEnvironment environment =
                environmentWith("management.endpoints.web.base-path", "/ops");

        // WHEN
        processor.postProcessEnvironment(environment, new SpringApplication());

        // THEN
        assertThat(environment.getProperty("management.endpoints.web.base-path")).isEqualTo("/ops");
    }

    private static StandardEnvironment environmentWith(String key, String value) {
        StandardEnvironment environment = new StandardEnvironment();
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource("test", Map.of(key, value)));

        return environment;
    }
}
