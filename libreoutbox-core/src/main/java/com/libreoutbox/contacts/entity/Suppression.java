// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.contacts.model.SuppressionReason;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * An address that must not receive email. A row without {@code suppressedAt} only counts soft
 * bounces of an address that has not reached the suppression threshold yet.
 */
@Getter
@Entity
@Table(name = "suppressions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Suppression extends WorkspaceScopedEntity {
    @Column(nullable = false, updatable = false, length = 320)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private SuppressionReason reason;

    @Column(name = "suppressed_at")
    private Instant suppressedAt;

    @Column(name = "soft_bounce_count", nullable = false)
    private int softBounceCount;

    public Suppression(UUID workspaceId, String email) {
        super(workspaceId);
        this.email = email;
    }

    public boolean isActive() {
        return suppressedAt != null;
    }

    /**
     * Suppresses the address. An existing suppression keeps its reason unless the new one is more
     * severe.
     */
    public void suppress(SuppressionReason newReason, Instant now) {
        if (reason == null || newReason.severity() > reason.severity()) {
            reason = newReason;
        }

        if (suppressedAt == null) {
            suppressedAt = now;
        }
    }

    /** Counts a soft bounce and returns the new count. */
    public int countSoftBounce() {
        softBounceCount++;

        return softBounceCount;
    }
}
