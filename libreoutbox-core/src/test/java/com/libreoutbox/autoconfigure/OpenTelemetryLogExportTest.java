// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

class OpenTelemetryLogExportTest {

    @Test
    void given_noLogExporter_when_initialized_then_noAppenderIsAttached() {
        // GIVEN
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("openTelemetry", OpenTelemetry.noop());
        OpenTelemetryLogExport export = export(beans);

        // WHEN
        export.afterSingletonsInstantiated();

        // THEN
        assertThat(export.isAttached()).isFalse();
        assertThat(root().getAppender(OpenTelemetryLogExport.APPENDER_NAME)).isNull();
    }

    @Test
    void given_logExporter_when_initializedAndDestroyed_then_appenderIsAttachedAndRemoved() {
        // GIVEN
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("openTelemetry", OpenTelemetry.noop());
        beans.registerSingleton("exporter", mock(LogRecordExporter.class));
        OpenTelemetryLogExport export = export(beans);

        // WHEN
        export.afterSingletonsInstantiated();
        boolean attached = root().getAppender(OpenTelemetryLogExport.APPENDER_NAME) != null;
        export.destroy();

        // THEN
        assertThat(attached).isTrue();
        assertThat(root().getAppender(OpenTelemetryLogExport.APPENDER_NAME)).isNull();
    }

    private static OpenTelemetryLogExport export(DefaultListableBeanFactory beans) {
        return new OpenTelemetryLogExport(
                beans.getBeanProvider(OpenTelemetry.class),
                beans.getBeanProvider(LogRecordExporter.class));
    }

    private static Logger root() {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();

        return context.getLogger(Logger.ROOT_LOGGER_NAME);
    }
}
