// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** The outcome of validating a definition. */
@Schema(description = "Validation result of a sequence definition")
public record SequenceValidationResponse(
        @Schema(description = "Whether the definition can be saved") boolean valid,
        List<DefinitionProblemResponse> errors,
        @Schema(
                        description =
                                "References that do not exist yet (templates, webhook endpoints,"
                                        + " audiences); publishing fails until they do")
                List<DefinitionProblemResponse> warnings) {}
