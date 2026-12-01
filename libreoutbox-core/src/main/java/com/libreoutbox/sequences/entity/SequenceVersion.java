// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.sequences.model.SequenceDefinition;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * An immutable published snapshot of a sequence definition, deployed to the engine as the process
 * definition {@code processDefinitionId}; runs execute one version.
 */
@Getter
@Entity
@Immutable
@Table(name = "sequence_versions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SequenceVersion extends WorkspaceScopedEntity {
    @Column(name = "sequence_id", nullable = false, updatable = false)
    private UUID sequenceId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @Convert(converter = SequenceDefinitionConverter.class)
    @Column(nullable = false, updatable = false, length = 262_144)
    private SequenceDefinition definition;

    @Column(name = "definition_hash", nullable = false, updatable = false, length = 64)
    private String definitionHash;

    @Column(name = "published_by", updatable = false)
    private UUID publishedBy;

    @Column(name = "process_definition_id", nullable = false, updatable = false, length = 64)
    private String processDefinitionId;

    public SequenceVersion(
            Sequence sequence, int versionNumber, UUID publishedBy, String processDefinitionId) {
        super(sequence.getWorkspaceId());
        this.sequenceId = sequence.getId();
        this.versionNumber = versionNumber;
        this.definition = sequence.getDraft();
        this.definitionHash = sequence.getDraftHash();
        this.publishedBy = publishedBy;
        this.processDefinitionId = processDefinitionId;
    }
}
