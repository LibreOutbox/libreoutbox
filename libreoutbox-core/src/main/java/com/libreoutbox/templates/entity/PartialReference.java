// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.templates.model.ReferenceSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A template draft or a partial that uses a partial directly (by name). */
@Getter
@Entity
@Table(name = "partial_references")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PartialReference extends WorkspaceScopedEntity {
    @Enumerated(EnumType.STRING)
    @Column(name = "source_kind", nullable = false, updatable = false, length = 20)
    private ReferenceSource sourceKind;

    @Column(name = "source_id", nullable = false, updatable = false)
    private UUID sourceId;

    @Column(name = "source_name", nullable = false, length = 100)
    private String sourceName;

    @Column(name = "partial_name", nullable = false, updatable = false, length = 100)
    private String partialName;

    public PartialReference(
            UUID workspaceId,
            ReferenceSource sourceKind,
            UUID sourceId,
            String sourceName,
            String partialName) {
        super(workspaceId);
        this.sourceKind = sourceKind;
        this.sourceId = sourceId;
        this.sourceName = sourceName;
        this.partialName = partialName;
    }
}
