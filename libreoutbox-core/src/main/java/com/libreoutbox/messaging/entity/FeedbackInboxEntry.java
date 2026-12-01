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

/** A stored feedback event that still has to be applied; deleted once applied or given up. */
@Getter
@Entity
@Table(name = "feedback_inbox")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FeedbackInboxEntry implements Persistable<UUID> {
    @Id
    @Column(name = "event_id")
    private UUID eventId;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "available_at", nullable = false)
    private Instant availableAt;

    @Column(nullable = false)
    private int attempts;

    @Transient private boolean fresh = true;

    public FeedbackInboxEntry(UUID eventId, UUID workspaceId, Instant availableAt) {
        this.eventId = eventId;
        this.workspaceId = workspaceId;
        this.availableAt = availableAt;
    }

    /** Holds the entry for the worker that claimed it until the given time, without an attempt. */
    public void holdUntil(Instant availableAt) {
        this.availableAt = availableAt;
    }

    /** Tries again later; returns the number of attempts so far. */
    public int postpone(Instant availableAt) {
        this.availableAt = availableAt;
        attempts++;

        return attempts;
    }

    @Override
    public UUID getId() {
        return eventId;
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
