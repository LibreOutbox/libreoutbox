// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.entity;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * An event reported by a client (such as {@code order.completed}) or emitted by LibreOutbox itself
 * ({@code email.*}, {@code contact.*}). Immutable once stored; {@code eventId} is unique per
 * workspace and makes ingestion idempotent.
 */
@Getter
@Entity
@Table(name = "events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IncomingEvent extends WorkspaceScopedEntity {
    @Column(name = "event_id", nullable = false, updatable = false, length = 200)
    private String eventId;

    @Column(nullable = false, updatable = false, length = 100)
    private String name;

    @Column(name = "contact_id", updatable = false)
    private UUID contactId;

    @Column(name = "correlation_key", updatable = false, length = 200)
    private String correlationKey;

    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Convert(converter = JsonMapConverter.class)
    @Column(nullable = false, updatable = false)
    private Map<String, Object> data = new LinkedHashMap<>();

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    public IncomingEvent(
            UUID workspaceId,
            String eventId,
            String name,
            UUID contactId,
            String correlationKey,
            Map<String, Object> data,
            Instant occurredAt) {
        super(workspaceId);
        this.eventId = eventId;
        this.name = name;
        this.contactId = contactId;
        this.correlationKey = correlationKey;
        this.data = new LinkedHashMap<>(data);
        this.occurredAt = occurredAt;
    }
}
