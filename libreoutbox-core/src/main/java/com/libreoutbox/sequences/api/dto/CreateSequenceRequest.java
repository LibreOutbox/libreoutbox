// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.common.validation.ResourceKey;
import com.libreoutbox.sequences.model.SequenceDefinition;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Creates a sequence draft. The definition is validated as a whole (errors are reported as {@code
 * definition.<path>} fields); missing templates and webhook endpoints are only reported at publish.
 */
@Schema(description = "A new sequence")
public record CreateSequenceRequest(
        @Schema(example = "onboarding") @NotBlank @ResourceKey String key,
        @Schema(example = "Onboarding") @NotBlank @Size(max = 100) String name,
        @Schema(example = "Welcomes new users") @Size(max = 1000) String description,
        @NotNull SequenceDefinition definition) {}
