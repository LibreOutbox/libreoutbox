// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.messaging.model.AttemptOutcome;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One submission attempt of a message (immutable). */
@Getter
@Entity
@Table(name = "delivery_attempts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeliveryAttempt extends WorkspaceScopedEntity {
    @Column(name = "message_id", nullable = false, updatable = false)
    private UUID messageId;

    @Column(name = "attempt_number", nullable = false, updatable = false)
    private int attemptNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private AttemptOutcome outcome;

    @Column(name = "error_code", updatable = false, length = 100)
    private String errorCode;

    public DeliveryAttempt(
            UUID workspaceId,
            UUID messageId,
            int attemptNumber,
            AttemptOutcome outcome,
            String errorCode) {
        super(workspaceId);
        this.messageId = messageId;
        this.attemptNumber = attemptNumber;
        this.outcome = outcome;
        this.errorCode = errorCode;
    }
}
