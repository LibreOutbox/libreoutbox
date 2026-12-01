// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.repository;

import com.libreoutbox.templates.entity.Template;
import com.libreoutbox.templates.model.TemplateCategory;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;

/** Templates; every query is scoped by workspace. */
public interface TemplateRepository
        extends JpaRepository<Template, UUID>, JpaSpecificationExecutor<Template> {
    Page<Template> findByWorkspaceId(UUID workspaceId, Pageable pageable);

    Page<Template> findByWorkspaceIdAndCategory(
            UUID workspaceId, TemplateCategory category, Pageable pageable);

    Optional<Template> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    Optional<Template> findByWorkspaceIdAndKey(UUID workspaceId, String key);

    boolean existsByWorkspaceIdAndKey(UUID workspaceId, String key);

    /** Locks the template row so concurrent publishes are serialized. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Template> findForUpdateByIdAndWorkspaceId(UUID id, UUID workspaceId);
}
