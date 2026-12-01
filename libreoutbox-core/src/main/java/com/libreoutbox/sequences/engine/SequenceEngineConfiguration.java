// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.database.DatabaseSchemas;
import com.libreoutbox.sequences.service.SequenceStepRunner;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.sql.DataSource;
import org.flowable.common.engine.impl.async.DefaultAsyncTaskExecutor;
import org.flowable.engine.RuntimeService;
import org.flowable.job.service.impl.asyncexecutor.AbstractAsyncExecutor;
import org.flowable.job.service.impl.asyncexecutor.AsyncExecutor;
import org.flowable.job.service.impl.asyncexecutor.AsyncJobExecutorConfiguration;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configures the Flowable process engine started by Flowable's Spring Boot auto-configuration (its
 * static settings are in {@code libreoutbox-defaults.yml}).
 *
 * <ul>
 *   <li>Tables live in the {@code flowable} schema; Flowable sets it on its connections and creates
 *       and upgrades its own tables (it owns that persistence; LibreOutbox's Liquibase never
 *       touches it). The engine joins Spring's (JPA) transactions on the shared data source, so a
 *       step's read-model writes and the engine's state commit atomically.
 *   <li>The engine reads LibreOutbox's {@link Clock}.
 *   <li>Expressions can only reach the two step delegates (a restricted bean map instead of the
 *       whole application context), on top of the compiler writing every expression itself.
 *   <li>Jobs are executed only on {@code worker} nodes (when {@code
 *       libreoutbox.sequences.enabled}), by a dedicated, bounded thread pool sized by {@code
 *       libreoutbox.sequences.engine.*}.
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
class SequenceEngineConfiguration {
    static final String THREAD_NAME_PATTERN = "sequence-job-%d";

    @Bean(initMethod = "start", destroyMethod = "shutdown")
    DefaultAsyncTaskExecutor libreOutboxSequenceJobThreads(LibreOutboxProperties properties) {
        LibreOutboxProperties.Engine engine = properties.sequences().engine();
        DefaultAsyncTaskExecutor threads = new DefaultAsyncTaskExecutor();
        threads.setCorePoolSize(engine.threads());
        threads.setMaxPoolSize(engine.threads());
        threads.setQueueSize(engine.queueCapacity());
        threads.setThreadPoolNamingPattern(THREAD_NAME_PATTERN);

        return threads;
    }

    @Bean
    EngineConfigurationConfigurer<SpringProcessEngineConfiguration> libreOutboxSequenceEngine(
            DataSource dataSource,
            Clock clock,
            LibreOutboxProperties properties,
            SequenceStepDelegate stepDelegate,
            SequenceExpireDelegate expireDelegate,
            SequenceStepRunner runner,
            ObjectProvider<RuntimeService> runtime,
            DefaultAsyncTaskExecutor libreOutboxSequenceJobThreads) {
        LibreOutboxProperties.Engine settings = properties.sequences().engine();

        return engine -> {
            engine.setDatabaseSchema(engineSchema(dataSource));
            engine.setClock(new EngineClock(clock));
            engine.setBeans(
                    Map.of(
                            SequenceCompiler.STEP_DELEGATE, stepDelegate,
                            SequenceCompiler.EXPIRE_DELEGATE, expireDelegate));
            engine.setEventListeners(List.of(new DeadLetterListener(runner, runtime)));
            engine.setProcessDefinitionCacheLimit(settings.definitionCacheSize());
            engine.setAsyncExecutorNumberOfRetries(settings.jobRetries());
            engine.setAsyncFailedJobWaitTime(Math.toIntExact(settings.retryDelay().toSeconds()));
            engine.setDefaultFailedJobWaitTime(Math.toIntExact(settings.retryDelay().toSeconds()));
            engine.setAsyncExecutorActivate(executesJobs(properties));
            configureJobExecutor(
                    engine.getAsyncExecutor(), settings, libreOutboxSequenceJobThreads);
        };
    }

    /** Jobs run on worker nodes only, and not while sequences are switched off. */
    static boolean executesJobs(LibreOutboxProperties properties) {
        return properties.sequences().enabled() && properties.hasRole(NodeRole.WORKER);
    }

    static void configureJobExecutor(
            AsyncExecutor executor,
            LibreOutboxProperties.Engine settings,
            DefaultAsyncTaskExecutor threads) {
        executor.setTaskExecutor(threads);

        if (executor instanceof AbstractAsyncExecutor abstractExecutor) {
            AsyncJobExecutorConfiguration configuration = abstractExecutor.getConfiguration();
            configuration.setMaxAsyncJobsDuePerAcquisition(settings.jobsPerAcquisition());
            configuration.setMaxTimerJobsPerAcquisition(settings.timersPerAcquisition());
            configuration.setDefaultAsyncJobAcquireWaitTime(settings.acquireInterval());
            configuration.setDefaultTimerJobAcquireWaitTime(settings.acquireInterval());
            configuration.setAsyncJobLockTime(settings.jobLockTime());
            configuration.setTimerLockTime(settings.jobLockTime());
            configuration.setGlobalAcquireLockEnabled(settings.globalAcquireLock());
        }
    }

    /**
     * The engine schema as the database stores unquoted identifiers: {@code flowable} on
     * PostgreSQL, {@code FLOWABLE} on H2 ({@link Connection#setSchema} takes the stored name).
     */
    static String engineSchema(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection()) {
            return connection.getMetaData().storesUpperCaseIdentifiers()
                    ? DatabaseSchemas.FLOWABLE.toUpperCase(Locale.ROOT)
                    : DatabaseSchemas.FLOWABLE;
        } catch (SQLException exception) {
            throw new IllegalStateException("Cannot read the database metadata", exception);
        }
    }
}
