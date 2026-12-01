// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.RepositoryService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Empties every LibreOutbox table between tests, removes every sequence deployment (with its
 * process instances and jobs) from the engine and resets the installation to "not set up", so each
 * test starts from a fresh installation. Test-only infrastructure; features never use raw SQL.
 */
@Component
@RequiredArgsConstructor
public class DatabaseCleaner {
    private final JdbcTemplate jdbc;
    private final RepositoryService engineRepository;

    public void clean() {
        engineRepository
                .createDeploymentQuery()
                .list()
                .forEach(deployment -> engineRepository.deleteDeployment(deployment.getId(), true));

        List<String> tables =
                jdbc
                        .queryForList(
                                "select table_name from information_schema.tables"
                                        + " where lower(table_schema) = 'libreoutbox'"
                                        + " and lower(table_name) not in ('installation', 'databasechangelog', 'databasechangeloglock')",
                                String.class)
                        .stream()
                        .map(table -> "libreoutbox." + table)
                        .toList();

        if (TestDatabase.isPostgres()) {
            if (!tables.isEmpty()) {
                jdbc.execute("truncate table " + String.join(", ", tables) + " cascade");
            }
        } else {
            jdbc.execute("set referential_integrity false");
            tables.forEach(table -> jdbc.execute("truncate table " + table));
            jdbc.execute("set referential_integrity true");
        }

        jdbc.update("update libreoutbox.installation set setup_completed_at = null");
    }
}
