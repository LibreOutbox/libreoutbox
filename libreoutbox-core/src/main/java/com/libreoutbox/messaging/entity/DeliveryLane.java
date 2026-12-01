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
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * The delivery lane of one provider: when it next has due work, and its token bucket (the
 * provider's send rate limit, shared by every worker node because they lock this row while
 * claiming). Lanes are claimed in {@code nextDueAt} order, which serves providers round robin.
 */
@Getter
@Entity
@Table(name = "delivery_lanes")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeliveryLane implements Persistable<UUID> {
    @Id
    @Column(name = "provider_id")
    private UUID providerId;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "next_due_at")
    private Instant nextDueAt;

    @Column(name = "empty_since")
    private Instant emptySince;

    @Column(nullable = false)
    private double tokens;

    @Column(name = "refilled_at", nullable = false)
    private Instant refilledAt;

    @Column(name = "rate_per_second", nullable = false)
    private int ratePerSecond;

    @Transient private boolean fresh = true;

    public DeliveryLane(UUID providerId, UUID workspaceId, int ratePerSecond, Instant now) {
        this.providerId = providerId;
        this.workspaceId = workspaceId;
        this.ratePerSecond = ratePerSecond;
        this.tokens = ratePerSecond;
        this.refilledAt = now;
        this.nextDueAt = now;
    }

    /**
     * Refills the bucket (capacity: one second of sends) and returns the whole tokens available.
     */
    public int refill(Instant now) {
        double elapsed = Math.max(0, Duration.between(refilledAt, now).toNanos() / 1e9);
        tokens = Math.min(ratePerSecond, tokens + elapsed * ratePerSecond);
        refilledAt = now;

        return (int) Math.floor(tokens);
    }

    public void consume(int sends) {
        tokens -= sends;
    }

    /** When the bucket holds a whole token again. */
    public Instant nextToken(Instant now) {
        double missing = Math.max(0, 1 - tokens);

        return now.plusNanos((long) Math.ceil(missing / ratePerSecond * 1e9));
    }

    /** The lane has due work at {@code at} (no earlier than {@code now}, for round robin). */
    public void scheduleAt(Instant at) {
        this.nextDueAt = at;
        this.emptySince = null;
    }

    /**
     * The lane had no pending entries. It is checked once more after {@code recheck} before it goes
     * idle, so an entry committed concurrently with this claim is never stranded.
     */
    public void markEmpty(Instant now, Duration recheck) {
        if (emptySince != null && !emptySince.isAfter(now.minus(recheck))) {
            this.nextDueAt = null;
        } else {
            this.emptySince = emptySince == null ? now : emptySince;
            this.nextDueAt = now.plus(recheck);
        }
    }

    public void changeRate(int ratePerSecond) {
        this.ratePerSecond = ratePerSecond;
    }

    @Override
    public UUID getId() {
        return providerId;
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
