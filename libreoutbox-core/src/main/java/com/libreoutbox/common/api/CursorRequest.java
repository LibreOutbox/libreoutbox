// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import com.libreoutbox.common.config.PaginationProperties;
import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The paging parameters of a cursor-paged list ({@code ?cursor=...&size=...}).
 *
 * @param cursor the {@code page.nextCursor} of the previous page; omitted for the first page
 * @param size the page size, clamped to {@code libreoutbox.pagination.max-size}
 */
public record CursorRequest(
        @Parameter(description = "page.nextCursor of the previous page; omit for the first page")
                @Size(max = 200)
                @Nullable String cursor,
        @Parameter(description = "Page size (default 20, at most 100)") @Nullable Integer size) {

    /** The first page with the given size. */
    public static CursorRequest first(int size) {
        return new CursorRequest(null, size);
    }

    /** The position to continue after, or empty for the first page. */
    public Optional<KeysetCursor> after() {
        return cursor == null || cursor.isBlank()
                ? Optional.empty()
                : Optional.of(KeysetCursor.parse(cursor));
    }

    /** The bounded page size. */
    public int limit(PaginationProperties properties) {
        return properties.clamp(size);
    }
}
