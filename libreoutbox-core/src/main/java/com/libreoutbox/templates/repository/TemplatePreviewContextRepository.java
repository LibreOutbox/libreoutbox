// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.repository;

import com.libreoutbox.templates.entity.TemplatePreviewContext;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Preview contexts, one per template, always looked up within a workspace. */
public interface TemplatePreviewContextRepository
        extends JpaRepository<TemplatePreviewContext, UUID> {
    Optional<TemplatePreviewContext> findByWorkspaceIdAndTemplateId(
            UUID workspaceId, UUID templateId);
}
