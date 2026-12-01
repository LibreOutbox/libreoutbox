// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.config.TestProperties;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.EnumSet;
import java.util.TimeZone;
import javax.sql.DataSource;
import org.flowable.common.engine.impl.async.DefaultAsyncTaskExecutor;
import org.flowable.job.service.impl.asyncexecutor.AsyncJobExecutorConfiguration;
import org.flowable.job.service.impl.asyncexecutor.DefaultAsyncJobExecutor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SequenceEngineConfigurationTest {
    private static LibreOutboxProperties properties(boolean enabled, NodeRole... roles) {
        LibreOutboxProperties base = TestProperties.defaults();
        LibreOutboxProperties.Sequences sequences = base.sequences();

        return new LibreOutboxProperties(
                base.publicUrl(),
                base.dashboardUrl(),
                EnumSet.of(roles[0], roles),
                base.identity(),
                base.security(),
                base.network(),
                base.encryption(),
                base.delivery(),
                new LibreOutboxProperties.Sequences(
                        enabled,
                        sequences.scheduleInterval(),
                        sequences.batchSize(),
                        sequences.maxStepsPerRun(),
                        sequences.engine(),
                        sequences.webhooks()),
                base.database());
    }

    @ParameterizedTest
    @CsvSource({"true, WORKER, true", "true, API, false", "false, WORKER, false"})
    void given_rolesAndSwitch_when_executesJobs_then_onlyEnabledWorkers(
            boolean enabled, NodeRole role, boolean expected) {
        // WHEN
        boolean executes = SequenceEngineConfiguration.executesJobs(properties(enabled, role));

        // THEN
        assertThat(executes).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"true, FLOWABLE", "false, flowable"})
    void given_identifierCase_when_engineSchema_then_storedName(boolean upper, String expected)
            throws SQLException {
        // GIVEN
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.storesUpperCaseIdentifiers()).thenReturn(upper);

        // WHEN
        String schema = SequenceEngineConfiguration.engineSchema(dataSource);

        // THEN
        assertThat(schema).isEqualTo(expected);
    }

    @Test
    void given_unreachableDatabase_when_engineSchema_then_fails() throws SQLException {
        // GIVEN
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenThrow(new SQLException("down"));

        // WHEN
        // THEN
        assertThatThrownBy(() -> SequenceEngineConfiguration.engineSchema(dataSource))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void given_settings_when_configureJobExecutor_then_acquisitionAndThreadsApplied() {
        // GIVEN
        DefaultAsyncJobExecutor executor = new DefaultAsyncJobExecutor();
        DefaultAsyncTaskExecutor threads = mock(DefaultAsyncTaskExecutor.class);
        LibreOutboxProperties.Engine settings = TestProperties.defaults().sequences().engine();

        // WHEN
        SequenceEngineConfiguration.configureJobExecutor(executor, settings, threads);

        // THEN
        AsyncJobExecutorConfiguration configuration = executor.getConfiguration();
        assertThat(executor.getTaskExecutor()).isSameAs(threads);
        assertThat(configuration.getMaxAsyncJobsDuePerAcquisition())
                .isEqualTo(settings.jobsPerAcquisition());
        assertThat(configuration.getAsyncJobLockTime()).isEqualTo(settings.jobLockTime());
        assertThat(configuration.isGlobalAcquireLockEnabled()).isTrue();
    }

    @Test
    void given_libreOutboxClock_when_engineReadsTime_then_sameInstantAndReadOnly() {
        // GIVEN
        Instant now = Instant.parse("2026-11-28T10:00:00Z");
        EngineClock clock = new EngineClock(Clock.fixed(now, ZoneOffset.UTC));

        // WHEN
        Date time = clock.getCurrentTime();

        // THEN
        assertThat(time.toInstant()).isEqualTo(now);
        assertThat(clock.getCurrentCalendar().toInstant()).isEqualTo(now);
        assertThat(clock.getCurrentTimeZone()).isEqualTo(TimeZone.getTimeZone("UTC"));
        assertThatThrownBy(() -> clock.setCurrentTime(Date.from(now)))
                .isInstanceOf(UnsupportedOperationException.class);
        clock.reset();
        assertThat(clock.getCurrentTime().toInstant()).isEqualTo(now);
        assertThat(Duration.between(now, clock.getCurrentTime().toInstant())).isZero();
    }
}
