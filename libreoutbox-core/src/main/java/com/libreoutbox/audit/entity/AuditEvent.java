// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audit.entity;

import com.libreoutbox.common.entity.BaseEntity;
import com.libreoutbox.common.security.PrincipalType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * A security-relevant action: who did what to which resource. Never contains secrets or content.
 */
@Getter
@Entity
@Table(name = "audit_events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditEvent extends BaseEntity {
    @Column(name = "workspace_id", updatable = false)
    private UUID workspaceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_type", length = 20, updatable = false)
    private PrincipalType actorType;

    /** The user (USER), API key (API_KEY) or OAuth grant (OAUTH_CLIENT); null for system. */
    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    /** The user behind the actor: the user, the API key's creator or the authorizing user. */
    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    /** The MCP client's name when the action happened (OAUTH_CLIENT), or null. */
    @Column(name = "actor_client_name", length = 200, updatable = false)
    private String actorClientName;

    @Column(nullable = false, length = 100, updatable = false)
    private String action;

    @Column(name = "target_type", length = 50, updatable = false)
    private String targetType;

    @Column(name = "target_id", length = 100, updatable = false)
    private String targetId;

    public AuditEvent(
            UUID workspaceId,
            PrincipalType actorType,
            UUID actorId,
            UUID actorUserId,
            String actorClientName,
            String action,
            String targetType,
            String targetId) {
        this.workspaceId = workspaceId;
        this.actorType = actorType;
        this.actorId = actorId;
        this.actorUserId = actorUserId;
        this.actorClientName = actorClientName;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
    }
}
