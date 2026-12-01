// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.common.json.JsonMapConverter;
import com.libreoutbox.contacts.model.ContactStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
 * A person who can receive email. The email address is stored normalized and is unique per
 * workspace, as is the optional external id.
 */
@Getter
@Setter
@Entity
@Table(name = "contacts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Contact extends WorkspaceScopedEntity {
    @Column(nullable = false, length = 320)
    private String email;

    @Column(name = "external_id", length = 255)
    private String externalId;

    /** Replaced as a whole on change so dirty checking always sees the new value. */
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Convert(converter = JsonMapConverter.class)
    @Column(nullable = false)
    private Map<String, Object> attributes = new LinkedHashMap<>();

    @Column(nullable = false)
    private boolean subscribed;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ContactStatus status;

    @Column(name = "unsubscribed_at")
    private Instant unsubscribedAt;

    public Contact(
            UUID workspaceId,
            String email,
            String externalId,
            Map<String, Object> attributes,
            boolean subscribed,
            ContactStatus status) {
        super(workspaceId);
        this.email = email;
        this.externalId = externalId;
        this.attributes = new LinkedHashMap<>(attributes);
        this.subscribed = subscribed;
        this.status = status;
    }
}
