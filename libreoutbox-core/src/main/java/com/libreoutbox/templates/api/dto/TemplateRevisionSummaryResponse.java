// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import com.libreoutbox.templates.model.TemplateCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A published revision without its bodies. */
@Schema(description = "A published template revision (summary)")
public record TemplateRevisionSummaryResponse(
        UUID id,
        int revision,
        TemplateCategory category,
        String subject,
        String contentHash,
        @Schema(description = "User who published it") @Nullable UUID publishedBy,
        Instant publishedAt) {}
