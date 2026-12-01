// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A partial with its current content. */
@Schema(description = "A partial or layout")
public record PartialResponse(
        UUID id,
        @Schema(description = "Key used in templates ({{> footer}})", example = "footer")
                String key,
        @Schema(description = "Human-readable name", example = "Footer") String name,
        @Nullable String description,
        String content,
        @Schema(description = "Current revision number", example = "3") int revision,
        @Schema(description = "Current revision id") @Nullable UUID revisionId,
        @Schema(description = "Data paths the partial reads") @Nullable List<String> variables,
        @Schema(description = "Partials it uses directly") @Nullable List<String> partials,
        @Schema(
                        description =
                                "Template drafts and partials that use it directly (at most 100;"
                                        + " only in single-partial responses). Published"
                                        + " templates keep the revision they were published"
                                        + " with until they are published again.")
                @Nullable List<PartialUsageResponse> usedBy,
        Instant createdAt,
        Instant updatedAt) {}
