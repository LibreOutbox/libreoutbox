// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.mapper;

import com.libreoutbox.templates.api.dto.PinnedPartialResponse;
import com.libreoutbox.templates.api.dto.TemplateResponse;
import com.libreoutbox.templates.api.dto.TemplateRevisionResponse;
import com.libreoutbox.templates.api.dto.TemplateRevisionSummaryResponse;
import com.libreoutbox.templates.entity.PartialRevision;
import com.libreoutbox.templates.entity.Template;
import com.libreoutbox.templates.entity.TemplateRevision;
import java.util.List;

/** Maps templates and revisions to responses. */
public final class TemplateMapper {
    private TemplateMapper() {}

    public static TemplateResponse toResponse(Template template) {
        return new TemplateResponse(
                template.getId(),
                template.getKey(),
                template.getName(),
                template.getCategory(),
                template.getSubject(),
                template.getPreheader(),
                template.getHtml(),
                template.getText(),
                template.getPublishedRevisionNumber(),
                template.getPublishedRevisionId(),
                template.hasUnpublishedChanges(),
                template.getDraftVariables(),
                template.getDraftPartials(),
                template.getCreatedAt(),
                template.getUpdatedAt());
    }

    public static TemplateRevisionSummaryResponse toSummary(TemplateRevision revision) {
        return new TemplateRevisionSummaryResponse(
                revision.getId(),
                revision.getRevisionNumber(),
                revision.getCategory(),
                revision.getSubject(),
                revision.getContentHash(),
                revision.getPublishedBy(),
                revision.getCreatedAt());
    }

    public static TemplateRevisionResponse toResponse(
            TemplateRevision revision, List<PartialRevision> pinned) {
        return new TemplateRevisionResponse(
                revision.getId(),
                revision.getTemplateId(),
                revision.getRevisionNumber(),
                revision.getCategory(),
                revision.getSubject(),
                revision.getPreheader(),
                revision.getHtml(),
                revision.getText(),
                revision.getContentHash(),
                revision.getPublishedBy(),
                revision.getVariables(),
                revision.getPartials(),
                pinned.stream()
                        .map(partial ->
                                new PinnedPartialResponse(
                                        partial.getKey(),
                                        partial.getId(),
                                        partial.getRevisionNumber()))
                        .toList(),
                revision.getCreatedAt());
    }
}
