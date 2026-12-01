// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Position of a page in a list. Offset-paged lists set {@code number}; keyset-paged lists (large,
 * append-mostly tables such as messages and events) set {@code nextCursor} instead. {@code
 * totalElements} is only counted where counting is cheap (small per-workspace tables), never on
 * tables that grow with sending volume, where {@code count(*)} would scan every row of the
 * workspace.
 *
 * @param number the zero-based page number, or {@code null} for keyset-paged lists
 * @param size the requested page size (after clamping to the maximum)
 * @param totalElements all matching elements, or {@code null} when the list is not counted
 * @param hasNext whether another page follows
 * @param nextCursor the opaque {@code cursor} of the next page of a keyset-paged list, or {@code
 *     null} on the last page and for offset-paged lists
 */
@Schema(description = "Position of a page in a list")
public record PageMetadata(
        @Schema(description = "Zero-based page number; null for cursor-paged lists")
                @Nullable Integer number,
        @Schema(description = "Page size") int size,
        @Schema(description = "All matching elements; null where the list is not counted")
                @Nullable Long totalElements,
        @Schema(description = "Whether another page follows") boolean hasNext,
        @Schema(
                        description =
                                "Opaque cursor of the next page (pass it as the cursor parameter);"
                                        + " null on the last page and for offset-paged lists")
                @Nullable String nextCursor) {}
