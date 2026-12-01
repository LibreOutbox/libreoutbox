// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;

/**
 * Creates the LibreOutbox schemas that do not exist yet, before Liquibase, JPA and the engines
 * start.
 *
 * <p>This cannot be a Liquibase change set: Liquibase keeps its tracking tables in the application
 * schema, so the schema must exist before the first change set runs, and Liquibase core has no
 * {@code createSchema} change type anyway. Existing schemas are detected through JDBC metadata
 * first, so a database user without the {@code CREATE} privilege on the database works when an
 * administrator created the schemas in advance; only missing schemas are created, with {@code IF
 * NOT EXISTS} so concurrently starting nodes do not race. Schema names are compile-time constants,
 * never user input.
 */
@Slf4j
class DatabaseSchemaInitializer implements InitializingBean {
    private final DataSource dataSource;
    private final List<String> schemas;

    DatabaseSchemaInitializer(DataSource dataSource, List<String> schemas) {
        this.dataSource = dataSource;
        this.schemas = List.copyOf(schemas);
    }

    @Override
    public void afterPropertiesSet() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            Set<String> existing = existingSchemas(connection.getMetaData());

            for (String schema : schemas) {
                if (!existing.contains(schema)) {
                    create(connection, schema);
                }
            }
        }
    }

    private static Set<String> existingSchemas(DatabaseMetaData metaData) throws SQLException {
        Set<String> names = new HashSet<>();

        try (ResultSet result = metaData.getSchemas()) {
            while (result.next()) {
                names.add(result.getString("TABLE_SCHEM").toLowerCase(Locale.ROOT));
            }
        }

        return names;
    }

    private static void create(Connection connection, String schema) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("create schema if not exists " + schema);
            log.info("Created database schema {}", schema);
        } catch (SQLException exception) {
            throw new IllegalStateException(
                    "Cannot create database schema '"
                            + schema
                            + "'. Grant the database user the CREATE privilege on the database or"
                            + " create the schema in advance.",
                    exception);
        }
    }
}
