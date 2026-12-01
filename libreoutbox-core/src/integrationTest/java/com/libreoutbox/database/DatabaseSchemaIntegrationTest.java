// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.database;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.support.IntegrationTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class DatabaseSchemaIntegrationTest extends IntegrationTest {
    @Autowired private JdbcTemplate jdbc;

    @ParameterizedTest
    @ValueSource(strings = {"libreoutbox", "flowable", "quartz"})
    void given_startedApplication_when_listingSchemas_then_schemaExists(String schema) {
        // WHEN
        Integer count =
                jdbc.queryForObject(
                        "select count(*) from information_schema.schemata where lower(schema_name) = ?",
                        Integer.class,
                        schema);

        // THEN
        assertThat(count).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({
        "libreoutbox, databasechangelog",
        "libreoutbox, databasechangeloglock",
        "libreoutbox, users",
        "libreoutbox, messages",
        "libreoutbox, sequence_run_waits",
        "flowable, act_ru_execution",
        "flowable, act_ru_job",
        "flowable, act_ru_timer_job",
        "flowable, act_ru_external_job",
        "flowable, act_re_procdef"
    })
    void given_migratedDatabase_when_listingTables_then_tableIsInSchema(
            String schema, String table) {
        // WHEN
        Integer count =
                jdbc.queryForObject(
                        "select count(*) from information_schema.tables"
                                + " where lower(table_schema) = ? and lower(table_name) = ?",
                        Integer.class,
                        schema,
                        table);

        // THEN
        assertThat(count).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({
        "libreoutbox, act_ru_execution",
        "flowable, act_hi_procinst",
        "flowable, act_id_user"
    })
    void given_engineStarted_when_listingTables_then_noEngineTablesOutsideItsSchemaOrUnused(
            String schema, String table) {
        // WHEN
        Integer count =
                jdbc.queryForObject(
                        "select count(*) from information_schema.tables"
                                + " where lower(table_schema) = ? and lower(table_name) = ?",
                        Integer.class,
                        schema,
                        table);

        // THEN
        assertThat(count).isZero();
    }
}
