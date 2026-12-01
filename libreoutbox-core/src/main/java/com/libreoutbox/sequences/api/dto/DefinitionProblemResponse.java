// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** A problem of a sequence definition. */
@Schema(description = "A problem of a sequence definition")
public record DefinitionProblemResponse(
        @Schema(
                        description = "Dotted location; empty for the whole definition",
                        example = "steps.welcome.next")
                String path,
        @Schema(example = "must name an existing step") String message) {}
