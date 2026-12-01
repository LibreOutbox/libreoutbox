// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import com.libreoutbox.templates.model.TemplateCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A template with its draft content and publication state. */
@Schema(description = "A template")
public record TemplateResponse(
        UUID id,
        String key,
        String name,
        TemplateCategory category,
        String subject,
        @Nullable String preheader,
        String html,
        @Nullable String text,
        @Schema(description = "Published revision number, or null when never published")
                @Nullable Integer publishedRevision,
        @Schema(description = "Published revision id, or null") @Nullable UUID publishedRevisionId,
        @Schema(description = "Whether the draft differs from the published revision")
                boolean hasUnpublishedChanges,
        @Schema(
                        description =
                                "Data paths the draft reads (for editor hints), such as"
                                        + " contact.email or data.items[].name; null when the"
                                        + " draft was saved before validation existed")
                @Nullable List<String> variables,
        @Schema(description = "Partials the draft uses, directly or through other partials")
                @Nullable List<String> partials,
        Instant createdAt,
        Instant updatedAt) {}
