// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** A partial revision a published template revision renders with. */
@Schema(description = "A partial revision pinned by a template revision")
public record PinnedPartialResponse(
        @Schema(description = "Key used in templates", example = "footer") String key,
        @Schema(description = "The partial revision") UUID revisionId,
        @Schema(description = "Revision number of the partial", example = "3") int revision) {}
