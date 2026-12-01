// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.entity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * An entity owned by one workspace. The workspace id is a plain column (not a relationship) so
 * features stay decoupled; repositories must always filter by it.
 */
@Getter
@MappedSuperclass
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class WorkspaceScopedEntity extends BaseEntity {
    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    protected WorkspaceScopedEntity(UUID workspaceId) {
        this.workspaceId = workspaceId;
    }
}
