// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DatabaseSchemaInitializerTest {
    private final DataSource dataSource = mock(DataSource.class);
    private final Connection connection = mock(Connection.class);
    private final DatabaseMetaData metaData = mock(DatabaseMetaData.class);
    private final ResultSet schemas = mock(ResultSet.class);
    private final Statement statement = mock(Statement.class);

    @BeforeEach
    void connect() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getSchemas()).thenReturn(schemas);
        when(connection.createStatement()).thenReturn(statement);
    }

    @Test
    void given_existingSchemaInUpperCase_when_initializing_then_onlyMissingSchemaIsCreated()
            throws SQLException {
        // GIVEN
        when(schemas.next()).thenReturn(true, false);
        when(schemas.getString("TABLE_SCHEM")).thenReturn("LIBREOUTBOX");
        DatabaseSchemaInitializer initializer =
                new DatabaseSchemaInitializer(dataSource, List.of("libreoutbox", "quartz"));

        // WHEN
        initializer.afterPropertiesSet();

        // THEN
        verify(statement).execute("create schema if not exists quartz");
        verify(statement, never()).execute("create schema if not exists libreoutbox");
    }

    @Test
    void given_missingPrivilege_when_initializing_then_failsWithGuidance() throws SQLException {
        // GIVEN
        when(schemas.next()).thenReturn(false);
        when(statement.execute(anyString())).thenThrow(new SQLException("permission denied"));
        DatabaseSchemaInitializer initializer =
                new DatabaseSchemaInitializer(dataSource, List.of("quartz"));

        // WHEN
        Throwable thrown = catchThrowable(initializer::afterPropertiesSet);

        // THEN
        assertThat(thrown)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'quartz'")
                .hasMessageContaining("CREATE privilege");
    }
}
