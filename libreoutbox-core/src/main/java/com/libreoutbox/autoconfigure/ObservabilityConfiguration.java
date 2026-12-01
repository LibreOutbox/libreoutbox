// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.zalando.logbook.BodyFilter;

/**
 * Log export over OTLP and the HTTP logging body policy; tracing and metrics come from Spring Boot.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "ch.qos.logback.classic.LoggerContext")
class ObservabilityConfiguration {
    /**
     * Drops every HTTP body from Logbook output. The {@code without-body} strategy already skips
     * bodies on the normal path, but responses written by security filters bypass the strategy;
     * this filter guarantees that no request or response body is ever logged.
     */
    @Bean
    BodyFilter libreOutboxNoHttpBodies() {
        return (contentType, body) -> "";
    }

    @Bean
    OpenTelemetryLogExport libreOutboxOpenTelemetryLogExport(
            ObjectProvider<OpenTelemetry> openTelemetry,
            ObjectProvider<LogRecordExporter> exporters) {
        return new OpenTelemetryLogExport(openTelemetry, exporters);
    }
}
