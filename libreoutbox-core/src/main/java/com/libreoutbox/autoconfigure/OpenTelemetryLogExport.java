// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;

/**
 * Sends application logs to the OTLP log exporter when one is configured, by attaching
 * OpenTelemetry's Logback appender to the root logger. Without an exporter (local development) no
 * appender is attached, so logging has no extra cost. Logs carry the trace and span of the current
 * request, so any OTLP-compatible backend can correlate logs with traces.
 */
class OpenTelemetryLogExport implements SmartInitializingSingleton, DisposableBean {
    static final String APPENDER_NAME = "LIBREOUTBOX_OTEL";

    private final ObjectProvider<OpenTelemetry> openTelemetry;
    private final ObjectProvider<LogRecordExporter> exporters;
    private OpenTelemetryAppender appender;

    OpenTelemetryLogExport(
            ObjectProvider<OpenTelemetry> openTelemetry,
            ObjectProvider<LogRecordExporter> exporters) {
        this.openTelemetry = openTelemetry;
        this.exporters = exporters;
    }

    @Override
    public void afterSingletonsInstantiated() {
        OpenTelemetry sdk = openTelemetry.getIfAvailable();

        if (sdk == null
                || exporters.stream().findAny().isEmpty()
                || !(LoggerFactory.getILoggerFactory() instanceof LoggerContext context)) {
            return;
        }

        appender = new OpenTelemetryAppender();
        appender.setName(APPENDER_NAME);
        appender.setContext(context);
        appender.setOpenTelemetry(sdk);
        appender.start();
        rootLogger(context).addAppender(appender);
    }

    @Override
    public void destroy() {
        if (appender != null
                && LoggerFactory.getILoggerFactory() instanceof LoggerContext context) {
            rootLogger(context).detachAppender(appender);
            appender.stop();
        }
    }

    boolean isAttached() {
        return appender != null;
    }

    private static Logger rootLogger(LoggerContext context) {
        return context.getLogger(Logger.ROOT_LOGGER_NAME);
    }
}
