// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Partial update of a partial: {@code null} fields are unchanged, an empty description clears it,
 * and changed content becomes the partial's next revision. The key cannot be changed.
 */
@Schema(description = "Partial update of a partial")
public record UpdatePartialRequest(
        @Schema(description = "Human-readable name", example = "Footer")
                @Size(min = 1, max = PartialLimits.NAME)
                @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank")
                String name,
        @Size(max = 500) String description,
        @Size(min = 1, max = PartialLimits.CONTENT)
                @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank")
                String content) {}
