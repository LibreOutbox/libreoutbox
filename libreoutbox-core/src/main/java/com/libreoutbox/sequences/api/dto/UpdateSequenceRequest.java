// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.common.validation.ResourceKey;
import com.libreoutbox.sequences.model.SequenceDefinition;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * Changes a sequence draft; omitted fields are unchanged and an empty description clears it. The
 * published version keeps running until the draft is published.
 */
@Schema(description = "Changes to a sequence draft")
public record UpdateSequenceRequest(
        @Schema(example = "onboarding") @ResourceKey String key,
        @Schema(example = "Onboarding") @Size(min = 1, max = 100) String name,
        @Size(max = 1000) String description,
        SequenceDefinition definition) {}
