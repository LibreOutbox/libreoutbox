// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.model.TriggerType;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A sequence: an editable draft definition, a pointer to the published version (whose trigger is
 * copied here for fast enrolment lookups) and the state of its schedule.
 */
@Getter
@Setter
@Entity
@Table(name = "sequences")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Sequence extends WorkspaceScopedEntity {
    @Column(name = "sequence_key", nullable = false, length = 100)
    private String key;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 1000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SequenceStatus status;

    @Convert(converter = SequenceDefinitionConverter.class)
    @Column(name = "draft_definition", nullable = false, length = 262_144)
    private SequenceDefinition draft;

    @Column(name = "draft_hash", nullable = false, length = 64)
    private String draftHash;

    @Column(name = "published_version_id")
    private UUID publishedVersionId;

    @Column(name = "published_version_number")
    private Integer publishedVersionNumber;

    @Column(name = "published_hash", length = 64)
    private String publishedHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", length = 20)
    private TriggerType triggerType;

    @Column(name = "trigger_event", length = 100)
    private String triggerEvent;

    @Column(name = "next_scheduled_at")
    private Instant nextScheduledAt;

    @Column(name = "schedule_cursor")
    private UUID scheduleCursor;

    public Sequence(UUID workspaceId, String key, String name, String description) {
        super(workspaceId);
        this.key = key;
        this.name = name;
        this.description = description;
        this.status = SequenceStatus.DRAFT;
    }

    public void setDraft(SequenceDefinition draft, String hash) {
        this.draft = draft;
        this.draftHash = hash;
    }

    /** Points to the version and copies its trigger; the schedule is set by the caller. */
    public void publish(SequenceVersion version) {
        SequenceDefinition definition = version.getDefinition();
        this.publishedVersionId = version.getId();
        this.publishedVersionNumber = version.getVersionNumber();
        this.publishedHash = version.getDefinitionHash();
        this.triggerType = definition.trigger().type();
        this.triggerEvent =
                definition.trigger().type() == TriggerType.EVENT
                        ? definition.trigger().event()
                        : null;
        this.status = SequenceStatus.ACTIVE;
    }

    /** Sets the next fire time of the schedule and restarts its audience scan. */
    public void schedule(Instant next) {
        this.nextScheduledAt = next;
        this.scheduleCursor = null;
    }

    /**
     * Remembers the scan position of a fire that spans several batches and makes the sequence due
     * at {@code at}, behind schedules that were due earlier, so due sequences take turns.
     */
    public void continueSchedule(UUID cursor, Instant at) {
        this.scheduleCursor = cursor;
        this.nextScheduledAt = at;
    }

    public boolean hasUnpublishedChanges() {
        return publishedHash == null || !publishedHash.equals(draftHash);
    }
}
