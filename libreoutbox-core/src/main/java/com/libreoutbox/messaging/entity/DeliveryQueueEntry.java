// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * A message that still has to be sent. {@code availableAt} is the due time, or the end of the lease
 * while a worker holds the entry ({@code claimToken} set), so an expired lease makes the entry
 * claimable again. The entry is deleted when the message becomes final.
 */
@Getter
@Entity
@Table(name = "delivery_queue")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeliveryQueueEntry implements Persistable<UUID> {
    @Id
    @Column(name = "message_id")
    private UUID messageId;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "lane_id", nullable = false, updatable = false)
    private UUID laneId;

    @Column(name = "template_revision_id", updatable = false)
    private UUID templateRevisionId;

    @Column(nullable = false, updatable = false)
    private int priority;

    @Column(name = "available_at", nullable = false)
    private Instant availableAt;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "claim_token")
    private UUID claimToken;

    @Transient private boolean fresh = true;

    public DeliveryQueueEntry(
            UUID messageId,
            UUID workspaceId,
            UUID laneId,
            UUID templateRevisionId,
            int priority,
            Instant availableAt) {
        this.messageId = messageId;
        this.workspaceId = workspaceId;
        this.laneId = laneId;
        this.templateRevisionId = templateRevisionId;
        this.priority = priority;
        this.availableAt = availableAt;
    }

    /**
     * Claims the entry for one attempt until {@code leaseUntil}.
     *
     * @return whether a previous claim was interrupted (its lease expired)
     */
    public boolean claim(UUID token, Instant leaseUntil) {
        boolean interrupted = claimToken != null;
        this.claimToken = token;
        this.availableAt = leaseUntil;
        this.attempts++;

        return interrupted;
    }

    /** Releases the claim; the attempt is only counted when it reached the provider. */
    public void release(Instant availableAt, boolean countAttempt) {
        this.claimToken = null;
        this.availableAt = availableAt;

        if (!countAttempt) {
            this.attempts = Math.max(0, attempts - 1);
        }
    }

    @Override
    public UUID getId() {
        return messageId;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    @PostLoad
    @PostPersist
    void markStored() {
        this.fresh = false;
    }
}
