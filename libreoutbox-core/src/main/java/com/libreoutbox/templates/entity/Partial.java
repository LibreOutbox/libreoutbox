// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A reusable template fragment or layout of a workspace, used by key ({@code {{> footer}}} or
 * {@code {{#> layout}}...{{/layout}}}) and shown by its name. The key never changes; every content
 * change is a new immutable {@link PartialRevision}.
 */
@Getter
@Entity
@Table(name = "template_partials")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Partial extends WorkspaceScopedEntity {
    @Column(name = "partial_key", nullable = false, updatable = false, length = 100)
    private String key;

    @Setter
    @Column(nullable = false, length = 100)
    private String name;

    @Setter
    @Column(length = 500)
    private String description;

    @Column(nullable = false, length = 262144)
    private String content;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(name = "current_revision_id")
    private UUID currentRevisionId;

    @Column(name = "current_revision_number", nullable = false)
    private int currentRevisionNumber;

    @Convert(converter = StringListConverter.class)
    @Column(length = 262144)
    private List<String> variables;

    @Convert(converter = StringListConverter.class)
    @Column(name = "referenced_partials", length = 16384)
    private List<String> referencedPartials;

    public Partial(
            UUID workspaceId,
            String key,
            String name,
            String description,
            String content,
            String contentHash) {
        super(workspaceId);
        this.key = key;
        this.name = name;
        this.description = description;
        this.content = content;
        this.contentHash = contentHash;
    }

    /** Makes the revision current, with what validation reported about its content. */
    public void revise(
            PartialRevision revision, List<String> variables, List<String> referencedPartials) {
        this.content = revision.getContent();
        this.contentHash = revision.getContentHash();
        this.currentRevisionId = revision.getId();
        this.currentRevisionNumber = revision.getRevisionNumber();
        this.variables = List.copyOf(variables);
        this.referencedPartials = List.copyOf(referencedPartials);
    }
}
