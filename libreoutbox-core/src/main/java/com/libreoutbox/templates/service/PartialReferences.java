// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.templates.entity.PartialReference;
import com.libreoutbox.templates.model.ReferenceSource;
import com.libreoutbox.templates.repository.PartialReferenceRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the direct partial references of template drafts and partials, within the caller's
 * transaction.
 */
@Component
@RequiredArgsConstructor
class PartialReferences {
    private final PartialReferenceRepository references;

    @Transactional(propagation = Propagation.MANDATORY)
    public void replace(
            UUID workspaceId,
            ReferenceSource kind,
            UUID sourceId,
            String sourceName,
            Collection<String> partialNames) {
        clear(workspaceId, sourceId);
        references.saveAll(
                partialNames.stream()
                        .map(name ->
                                new PartialReference(workspaceId, kind, sourceId, sourceName, name))
                        .toList());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void clear(UUID workspaceId, UUID sourceId) {
        references.deleteAll(references.findByWorkspaceIdAndSourceId(workspaceId, sourceId));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void rename(UUID workspaceId, UUID sourceId, String sourceName) {
        references.renameSource(workspaceId, sourceId, sourceName);
    }

    /** Up to {@code limit} templates and partials that use the partial directly. */
    @Transactional(readOnly = true)
    public List<PartialReference> usages(UUID workspaceId, String partialName, int limit) {
        return references.findByWorkspaceIdAndPartialNameOrderBySourceNameAsc(
                workspaceId, partialName, PageRequest.of(0, limit));
    }
}
