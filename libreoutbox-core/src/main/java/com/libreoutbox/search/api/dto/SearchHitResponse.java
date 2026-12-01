// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.search.api.dto;

import com.libreoutbox.search.model.SearchHitType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One record found by the quick search. */
@Schema(description = "A record found by the quick search")
public record SearchHitResponse(
        @Schema(description = "What kind of record it is") SearchHitType type,
        @Schema(description = "Its id (use it with the type's GET endpoint)") UUID id,
        @Schema(description = "Main label: an email, name, subject or event name") String label,
        @Schema(description = "Secondary label such as a key or status; null when there is none")
                @Nullable String secondaryLabel) {}
