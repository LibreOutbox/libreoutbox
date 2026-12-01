// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateContent;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** An immutable published snapshot of a template. */
@Getter
@Entity
@Immutable
@Table(name = "template_revisions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TemplateRevision extends WorkspaceScopedEntity {
    @Column(name = "template_id", nullable = false, updatable = false)
    private UUID templateId;

    @Column(name = "revision_number", nullable = false, updatable = false)
    private int revisionNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private TemplateCategory category;

    @Column(nullable = false, updatable = false, length = 1024)
    private String subject;

    @Column(updatable = false, length = 1024)
    private String preheader;

    @Column(name = "html_body", nullable = false, updatable = false, length = 524288)
    private String html;

    @Column(name = "text_body", updatable = false, length = 262144)
    private String text;

    @Column(name = "content_hash", nullable = false, updatable = false, length = 64)
    private String contentHash;

    @Column(name = "published_by", updatable = false)
    private UUID publishedBy;

    /** Data paths the revision reads ({@code null} for revisions published before Handlebars). */
    @Convert(converter = StringListConverter.class)
    @Column(updatable = false, length = 262144)
    private List<String> variables;

    /** Partials the revision uses, directly or indirectly. */
    @Convert(converter = StringListConverter.class)
    @Column(updatable = false, length = 16384)
    private List<String> partials;

    /** The partial revisions this revision was validated and published with. */
    @ElementCollection
    @CollectionTable(
            name = "template_revision_partials",
            joinColumns = @JoinColumn(name = "template_revision_id"))
    @Column(name = "partial_revision_id", nullable = false)
    private Set<UUID> partialRevisionIds = new LinkedHashSet<>();

    public TemplateRevision(
            Template template,
            int revisionNumber,
            TemplateContent content,
            String contentHash,
            UUID publishedBy,
            ValidatedPublication publication) {
        super(template.getWorkspaceId());
        this.templateId = template.getId();
        this.revisionNumber = revisionNumber;
        this.category = content.category();
        this.subject = content.subject();
        this.preheader = content.preheader();
        this.html = content.html();
        this.text = content.text();
        this.contentHash = contentHash;
        this.publishedBy = publishedBy;
        this.variables = List.copyOf(publication.variables());
        this.partials = List.copyOf(publication.partials());
        this.partialRevisionIds = new LinkedHashSet<>(publication.partialRevisionIds());
    }

    /**
     * What a revision is published with.
     *
     * @param variables data paths it reads
     * @param partials partial names it uses
     * @param partialRevisionIds the pinned partial revisions
     */
    public record ValidatedPublication(
            List<String> variables, List<String> partials, Set<UUID> partialRevisionIds) {}

    public TemplateContent content() {
        return new TemplateContent(category, subject, preheader, html, text);
    }
}
