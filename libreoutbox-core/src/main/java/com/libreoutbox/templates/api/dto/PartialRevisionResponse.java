// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A partial revision with its content. */
@Schema(description = "A partial revision")
public record PartialRevisionResponse(
        UUID id,
        @Nullable UUID partialId,
        @Schema(description = "Key of the partial, used in templates", example = "footer")
                String key,
        int revision,
        String content,
        String contentHash,
        @Nullable UUID createdBy,
        Instant createdAt) {}
