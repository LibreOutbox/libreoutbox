// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.common.database.DatabaseSchemas;
import javax.sql.DataSource;
import liquibase.integration.spring.SpringLiquibase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.jpa.autoconfigure.EntityManagerFactoryDependsOnPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;

/**
 * LibreOutbox's own Liquibase run. Change sets and the tracking tables live in the {@code
 * libreoutbox} schema, so LibreOutbox coexists with a host application that manages its own schema
 * with Liquibase; change sets for the {@code quartz} schema name it explicitly. JPA starts only
 * after the migration.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        prefix = "libreoutbox.database",
        name = "migrate",
        havingValue = "true",
        matchIfMissing = true)
class LiquibaseConfiguration {
    static final String BEAN_NAME = "libreOutboxLiquibase";

    @Bean(BEAN_NAME)
    @DependsOn(DatabaseConfiguration.SCHEMAS_BEAN_NAME)
    SpringLiquibase libreOutboxLiquibase(DataSource dataSource) {
        SpringLiquibase liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog("classpath:db/libreoutbox/changelog.yaml");
        liquibase.setDefaultSchema(DatabaseSchemas.APPLICATION);
        liquibase.setLiquibaseSchema(DatabaseSchemas.APPLICATION);

        return liquibase;
    }

    @Bean
    static EntityManagerFactoryDependsOnPostProcessor libreOutboxJpaDependsOnLiquibase() {
        return new EntityManagerFactoryDependsOnPostProcessor(BEAN_NAME);
    }
}
