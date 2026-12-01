// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.database;

import java.util.List;

/**
 * The database schemas LibreOutbox uses. Application tables (and Liquibase's tracking tables) live
 * in {@link #APPLICATION}; the sequence engine and the job scheduler own {@link #FLOWABLE} and
 * {@link #QUARTZ}. Separate schemas keep the three owners apart without table prefixes and let an
 * operator move the engine schemas to another database later.
 *
 * <p>The names are fixed: they appear in grants, backups and the self-hosting guide, and lower-case
 * unquoted identifiers resolve to the same schema on PostgreSQL and H2.
 */
public final class DatabaseSchemas {
    public static final String APPLICATION = "libreoutbox";
    public static final String FLOWABLE = "flowable";
    public static final String QUARTZ = "quartz";

    /** Every schema, in creation order. */
    public static final List<String> ALL = List.of(APPLICATION, FLOWABLE, QUARTZ);

    private DatabaseSchemas() {}
}
