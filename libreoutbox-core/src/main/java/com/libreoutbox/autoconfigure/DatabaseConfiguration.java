// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.common.database.DatabaseSchemas;
import javax.sql.DataSource;
import org.springframework.boot.jpa.autoconfigure.EntityManagerFactoryDependsOnPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Prepares the LibreOutbox database schemas before anything else touches the database. */
@Configuration(proxyBeanMethods = false)
class DatabaseConfiguration {
    static final String SCHEMAS_BEAN_NAME = "libreOutboxDatabaseSchemas";

    @Bean(SCHEMAS_BEAN_NAME)
    DatabaseSchemaInitializer libreOutboxDatabaseSchemas(DataSource dataSource) {
        return new DatabaseSchemaInitializer(dataSource, DatabaseSchemas.ALL);
    }

    @Bean
    static EntityManagerFactoryDependsOnPostProcessor libreOutboxJpaDependsOnSchemas() {
        return new EntityManagerFactoryDependsOnPostProcessor(SCHEMAS_BEAN_NAME);
    }

    @Bean
    static ProcessEngineDependsOnSchemasPostProcessor libreOutboxEngineDependsOnSchemas() {
        return new ProcessEngineDependsOnSchemasPostProcessor();
    }
}
