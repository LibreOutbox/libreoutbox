// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.entity;

import com.libreoutbox.campaigns.model.CampaignPauseReason;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.model.Guardrails;
import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.common.json.JsonMapConverter;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A one-off marketing broadcast of a template to an audience. Launching pins the template revision
 * and copies the audience definition, so later edits of either never change what a launched
 * campaign sends or to whom. Status changes go through the methods below; callers check that the
 * transition is allowed ({@code CampaignLifecyclePolicy}) while holding the row lock.
 */
@Getter
@Entity
@Table(name = "campaigns")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Campaign extends WorkspaceScopedEntity {
    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CampaignStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "pause_reason", length = 40)
    private CampaignPauseReason pauseReason;

    @Column(name = "template_id", nullable = false)
    private UUID templateId;

    @Column(name = "template_key", nullable = false, length = 100)
    private String templateKey;

    @Column(name = "template_revision_id")
    private UUID templateRevisionId;

    @Column(name = "audience_id", nullable = false)
    private UUID audienceId;

    /** {@code {}} until launch; only meaningful once {@link #templateRevisionId} is pinned. */
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Convert(converter = JsonMapConverter.class)
    @Column(name = "audience_definition", nullable = false)
    private Map<String, Object> audienceDefinition = new LinkedHashMap<>();

    @Column(name = "provider_id")
    private UUID providerId;

    /** Replaced as a whole on change so dirty checking always sees the new value. */
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Convert(converter = JsonMapConverter.class)
    @Column(nullable = false)
    private Map<String, Object> data = new LinkedHashMap<>();

    @Column(name = "max_sends_per_minute", nullable = false)
    private int maxSendsPerMinute;

    @Column(name = "max_hard_bounce_rate", nullable = false)
    private double maxHardBounceRate;

    @Column(name = "max_complaint_rate", nullable = false)
    private double maxComplaintRate;

    @Column(name = "minimum_submitted", nullable = false)
    private int minimumSubmitted;

    @Column(name = "scheduled_at")
    private Instant scheduledAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "expected_recipients")
    private Long expectedRecipients;

    @Column(name = "captured_recipients", nullable = false)
    private long capturedRecipients;

    @Column(name = "capture_cursor")
    private UUID captureCursor;

    @Column(name = "audience_captured", nullable = false)
    private boolean audienceCaptured;

    @Column(name = "dispatch_lease_until")
    private Instant dispatchLeaseUntil;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    public Campaign(UUID workspaceId, String name, UUID createdBy) {
        super(workspaceId);
        this.name = name;
        this.createdBy = createdBy;
        this.status = CampaignStatus.DRAFT;
    }

    public void rename(String name) {
        this.name = name;
    }

    public void useTemplate(UUID templateId, String templateKey) {
        this.templateId = templateId;
        this.templateKey = templateKey;
    }

    /** Follows a renamed template key; the pinned revision stays the same. */
    public void refreshTemplateKey(String templateKey) {
        this.templateKey = templateKey;
    }

    public void useAudience(UUID audienceId) {
        this.audienceId = audienceId;
    }

    public void useProvider(UUID providerId) {
        this.providerId = providerId;
    }

    public void replaceData(Map<String, Object> data) {
        this.data = new LinkedHashMap<>(data == null ? Map.of() : data);
    }

    public void limitSendsPerMinute(int maxSendsPerMinute) {
        this.maxSendsPerMinute = maxSendsPerMinute;
    }

    public Guardrails guardrails() {
        return new Guardrails(maxHardBounceRate, maxComplaintRate, minimumSubmitted);
    }

    public void useGuardrails(Guardrails guardrails) {
        this.maxHardBounceRate = guardrails.maxHardBounceRate();
        this.maxComplaintRate = guardrails.maxComplaintRate();
        this.minimumSubmitted = guardrails.minimumSubmitted();
    }

    /** An edited scheduled campaign needs a new launch: the pinned state is cleared. */
    public void returnToDraft() {
        status = CampaignStatus.DRAFT;
        templateRevisionId = null;
        audienceDefinition = new LinkedHashMap<>();
        expectedRecipients = null;
        scheduledAt = null;
    }

    /**
     * Pins what will be sent and to whom; the campaign is scheduled, or sending right away when
     * {@code startAt} is not in the future.
     */
    public void launch(
            UUID templateRevisionId,
            String templateKey,
            Map<String, Object> audienceDefinition,
            long expectedRecipients,
            Instant startAt,
            Instant now) {
        this.templateRevisionId = templateRevisionId;
        this.templateKey = templateKey;
        this.audienceDefinition = new LinkedHashMap<>(audienceDefinition);
        this.expectedRecipients = expectedRecipients;
        this.scheduledAt = startAt;
        this.status = CampaignStatus.SCHEDULED;

        if (!startAt.isAfter(now)) {
            start(now);
        }
    }

    public void start(Instant now) {
        status = CampaignStatus.SENDING;
        startedAt = now;
    }

    public void pause(CampaignPauseReason reason) {
        status = CampaignStatus.PAUSED;
        pauseReason = reason;
    }

    public void resume() {
        status = CampaignStatus.SENDING;
        pauseReason = null;
    }

    public void cancel(Instant now) {
        status = CampaignStatus.CANCELLED;
        pauseReason = null;
        completedAt = now;
    }

    public void complete(Instant now) {
        status = CampaignStatus.COMPLETED;
        completedAt = now;
    }

    /** Records one captured page: the scan position, the new recipients and whether it is done. */
    public void recordCapture(UUID cursor, int captured, boolean done) {
        captureCursor = cursor;
        capturedRecipients += captured;
        audienceCaptured = done;
    }

    public void claimDispatch(Instant leaseUntil) {
        dispatchLeaseUntil = leaseUntil;
    }

    public void releaseDispatch() {
        dispatchLeaseUntil = null;
    }

    public boolean isLaunched() {
        return templateRevisionId != null;
    }
}
