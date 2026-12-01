// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import com.libreoutbox.templates.model.ReferenceSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** A template draft or partial that uses a partial directly. */
@Schema(description = "Something that uses a partial")
public record PartialUsageResponse(
        @Schema(example = "TEMPLATE") ReferenceSource kind,
        UUID id,
        @Schema(description = "Template or partial key", example = "welcome") String key) {}
