// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.mapper;

import com.libreoutbox.templates.api.dto.PartialResponse;
import com.libreoutbox.templates.api.dto.PartialRevisionResponse;
import com.libreoutbox.templates.api.dto.PartialRevisionSummaryResponse;
import com.libreoutbox.templates.api.dto.PartialUsageResponse;
import com.libreoutbox.templates.entity.Partial;
import com.libreoutbox.templates.entity.PartialReference;
import com.libreoutbox.templates.entity.PartialRevision;
import java.util.List;

/** Maps partials and their revisions to responses. */
public final class PartialMapper {
    private PartialMapper() {}

    /** Without usages (lists). */
    public static PartialResponse toResponse(Partial partial) {
        return toResponse(partial, null);
    }

    public static PartialResponse toResponse(Partial partial, List<PartialReference> usages) {
        return new PartialResponse(
                partial.getId(),
                partial.getKey(),
                partial.getName(),
                partial.getDescription(),
                partial.getContent(),
                partial.getCurrentRevisionNumber(),
                partial.getCurrentRevisionId(),
                partial.getVariables(),
                partial.getReferencedPartials(),
                usages == null ? null : usages.stream().map(PartialMapper::toUsage).toList(),
                partial.getCreatedAt(),
                partial.getUpdatedAt());
    }

    public static PartialRevisionSummaryResponse toSummary(PartialRevision revision) {
        return new PartialRevisionSummaryResponse(
                revision.getId(),
                revision.getRevisionNumber(),
                revision.getContentHash(),
                revision.getCreatedBy(),
                revision.getCreatedAt());
    }

    public static PartialRevisionResponse toResponse(PartialRevision revision) {
        return new PartialRevisionResponse(
                revision.getId(),
                revision.getPartialId(),
                revision.getKey(),
                revision.getRevisionNumber(),
                revision.getContent(),
                revision.getContentHash(),
                revision.getCreatedBy(),
                revision.getCreatedAt());
    }

    private static PartialUsageResponse toUsage(PartialReference reference) {
        return new PartialUsageResponse(
                reference.getSourceKind(), reference.getSourceId(), reference.getSourceName());
    }
}
