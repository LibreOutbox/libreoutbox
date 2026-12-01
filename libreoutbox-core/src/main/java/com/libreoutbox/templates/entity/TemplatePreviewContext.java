// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.entity;

import com.libreoutbox.common.entity.WorkspaceScopedEntity;
import com.libreoutbox.common.json.JsonMapConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** The shared preview context of a template: a contact and sample data. */
@Getter
@Entity
@Table(name = "template_preview_contexts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TemplatePreviewContext extends WorkspaceScopedEntity {
    @Column(name = "template_id", nullable = false, updatable = false)
    private UUID templateId;

    @Column(name = "contact_id")
    private UUID contactId;

    @Convert(converter = JsonMapConverter.class)
    @Column(name = "sample_data", nullable = false, length = 65_536)
    private Map<String, Object> data = new LinkedHashMap<>();

    public TemplatePreviewContext(UUID workspaceId, UUID templateId) {
        super(workspaceId);
        this.templateId = templateId;
    }

    /** Replaces the context. */
    public void change(UUID contactId, Map<String, Object> data) {
        this.contactId = contactId;
        this.data = new LinkedHashMap<>(data);
    }

    @Override
    public String toString() {
        return "TemplatePreviewContext[templateId=" + templateId + "]";
    }
}
