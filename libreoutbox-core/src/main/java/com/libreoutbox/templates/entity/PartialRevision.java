// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * An immutable version of a partial. Published template revisions pin the revisions they were
 * published with; when the partial is deleted, its revisions stay (with {@code partialId} set to
 * {@code null} by the database) so those template revisions still render.
 */
@Getter
@Entity
@Immutable
@Table(name = "template_partial_revisions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PartialRevision extends WorkspaceScopedEntity {
    @Column(name = "partial_id", updatable = false)
    private UUID partialId;

    @Column(name = "partial_key", nullable = false, updatable = false, length = 100)
    private String key;

    @Column(name = "revision_number", nullable = false, updatable = false)
    private int revisionNumber;

    @Column(nullable = false, updatable = false, length = 262144)
    private String content;

    @Column(name = "content_hash", nullable = false, updatable = false, length = 64)
    private String contentHash;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    public PartialRevision(
            Partial partial,
            int revisionNumber,
            String content,
            String contentHash,
            UUID createdBy) {
        super(partial.getWorkspaceId());
        this.partialId = partial.getId();
        this.key = partial.getKey();
        this.revisionNumber = revisionNumber;
        this.content = content;
        this.contentHash = contentHash;
        this.createdBy = createdBy;
    }
}
