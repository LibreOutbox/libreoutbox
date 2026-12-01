// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateContent;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A template: an editable draft plus a pointer to the published revision. */
@Getter
@Setter
@Entity
@Table(name = "templates")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Template extends WorkspaceScopedEntity {
    @Column(name = "template_key", nullable = false, length = 100)
    private String key;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TemplateCategory category;

    @Column(name = "draft_subject", nullable = false, length = 1024)
    private String subject;

    @Column(name = "draft_preheader", length = 1024)
    private String preheader;

    @Column(name = "draft_html", nullable = false, length = 524288)
    private String html;

    @Column(name = "draft_text", length = 262144)
    private String text;

    @Column(name = "draft_hash", nullable = false, length = 64)
    private String draftHash;

    /** Data paths the draft reads, as reported by the renderer ({@code null} before validation). */
    @Convert(converter = StringListConverter.class)
    @Column(name = "draft_variables", length = 262144)
    private List<String> draftVariables;

    /** Partials the draft uses, directly or indirectly. */
    @Convert(converter = StringListConverter.class)
    @Column(name = "draft_partials", length = 16384)
    private List<String> draftPartials;

    @Column(name = "published_revision_id")
    private UUID publishedRevisionId;

    @Column(name = "published_revision_number")
    private Integer publishedRevisionNumber;

    @Column(name = "published_hash", length = 64)
    private String publishedHash;

    public Template(UUID workspaceId, String key, String name) {
        super(workspaceId);
        this.key = key;
        this.name = name;
    }

    public TemplateContent draft() {
        return new TemplateContent(category, subject, preheader, html, text);
    }

    public void setDraft(
            TemplateContent content, String hash, List<String> variables, List<String> partials) {
        this.draftVariables = List.copyOf(variables);
        this.draftPartials = List.copyOf(partials);
        this.category = content.category();
        this.subject = content.subject();
        this.preheader = content.preheader();
        this.html = content.html();
        this.text = content.text();
        this.draftHash = hash;
    }

    public void publish(TemplateRevision revision) {
        this.publishedRevisionId = revision.getId();
        this.publishedRevisionNumber = revision.getRevisionNumber();
        this.publishedHash = revision.getContentHash();
    }

    public boolean hasUnpublishedChanges() {
        return publishedHash == null || !publishedHash.equals(draftHash);
    }
}
