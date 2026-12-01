// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.common.json.JsonMapConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A saved set of contacts described by a predicate over {@code contact.*}. Campaigns copy the
 * definition when they launch, so editing or deleting an audience never changes a running campaign.
 */
@Getter
@Setter
@Entity
@Table(name = "audiences")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Audience extends WorkspaceScopedEntity {
    @Column(name = "resource_key", nullable = false, length = 100)
    private String key;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 1000)
    private String description;

    /** Replaced as a whole on change so dirty checking always sees the new value. */
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Convert(converter = JsonMapConverter.class)
    @Column(nullable = false)
    private Map<String, Object> definition = new LinkedHashMap<>();

    @Column(name = "archived_at")
    private Instant archivedAt;

    public Audience(
            UUID workspaceId,
            String key,
            String name,
            String description,
            Map<String, Object> definition) {
        super(workspaceId);
        this.key = key;
        this.name = name;
        this.description = description;
        this.definition = new LinkedHashMap<>(definition);
    }
}
