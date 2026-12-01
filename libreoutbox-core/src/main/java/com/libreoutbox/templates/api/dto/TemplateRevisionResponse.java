// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import com.libreoutbox.templates.model.TemplateCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A published revision with its content. */
@Schema(description = "A published template revision")
public record TemplateRevisionResponse(
        UUID id,
        UUID templateId,
        int revision,
        TemplateCategory category,
        String subject,
        @Nullable String preheader,
        String html,
        @Nullable String text,
        String contentHash,
        @Nullable UUID publishedBy,
        @Schema(description = "Data paths the revision reads") @Nullable List<String> variables,
        @Schema(description = "Partials the revision uses") @Nullable List<String> partials,
        @Schema(
                        description =
                                "The partial revisions this revision renders with, pinned when it"
                                        + " was published")
                List<PinnedPartialResponse> pinnedPartials,
        Instant publishedAt) {}
