// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.search.api.dto;

import com.libreoutbox.search.model.SearchQueryKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** The result of a quick search: hits grouped by type, at most {@code limit} per type. */
@Schema(description = "Quick search hits, grouped by type in a fixed order")
public record SearchResponse(
        @Schema(description = "The trimmed query") String query,
        @Schema(description = "How the query was classified") SearchQueryKind kind,
        @Schema(description = "Hits of the types the caller may read")
                List<SearchHitResponse> hits) {}
