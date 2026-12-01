// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.sequences.model.SequenceDefinition;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** A definition to validate without saving it. */
@Schema(description = "A sequence definition to validate")
public record ValidateSequenceRequest(@NotNull SequenceDefinition definition) {}
