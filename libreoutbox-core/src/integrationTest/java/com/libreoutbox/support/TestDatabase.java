// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Chooses the database of the integration test run from the {@code libreoutbox.test.database}
 * system property: an in-memory H2 database, or a PostgreSQL container shared by every test class.
 */
public final class TestDatabase {
    private static final String POSTGRES_IMAGE = "postgres:18-alpine";

    private static PostgreSQLContainer postgres;

    private TestDatabase() {}

    public static boolean isPostgres() {
        return "postgres".equals(System.getProperty("libreoutbox.test.database", "h2"));
    }

    public static void register(DynamicPropertyRegistry registry) {
        if (isPostgres()) {
            PostgreSQLContainer container = postgres();
            registry.add("spring.datasource.url", container::getJdbcUrl);
            registry.add("spring.datasource.username", container::getUsername);
            registry.add("spring.datasource.password", container::getPassword);
        } else {
            registry.add(
                    "spring.datasource.url", () -> "jdbc:h2:mem:libreoutbox;DB_CLOSE_DELAY=-1");
            registry.add("spring.datasource.username", () -> "sa");
            registry.add("spring.datasource.password", () -> "");
        }
    }

    private static synchronized PostgreSQLContainer postgres() {
        if (postgres == null) {
            // Every cached test application context keeps its own connection pool (several
            // contexts use different properties), which exceeds PostgreSQL's default of 100.
            postgres =
                    new PostgreSQLContainer(POSTGRES_IMAGE)
                            .withCommand("postgres", "-c", "max_connections=300");
            postgres.start();
        }

        return postgres;
    }
}
