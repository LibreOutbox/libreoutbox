// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.repository;

import com.libreoutbox.templates.entity.TemplateRevision;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Template revisions; every query is scoped by workspace. */
public interface TemplateRevisionRepository extends JpaRepository<TemplateRevision, UUID> {
    Optional<TemplateRevision> findFirstByWorkspaceIdAndTemplateIdOrderByRevisionNumberDesc(
            UUID workspaceId, UUID templateId);

    Page<TemplateRevision> findByWorkspaceIdAndTemplateId(
            UUID workspaceId, UUID templateId, Pageable pageable);

    Optional<TemplateRevision> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Optional<TemplateRevision> findByIdAndWorkspaceIdAndTemplateId(
            UUID id, UUID workspaceId, UUID templateId);
}
