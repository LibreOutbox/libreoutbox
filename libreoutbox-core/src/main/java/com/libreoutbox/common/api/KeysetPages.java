// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import com.libreoutbox.common.api.dto.PageResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Builds keyset pages from {@code limit + 1} rows read in {@link KeysetCursor#newestFirst} order:
 * the extra row only tells whether another page follows and is not returned.
 */
public final class KeysetPages {
    private KeysetPages() {}

    /**
     * The page of the first {@code limit} rows, with the cursor after the last returned row when
     * more rows were read.
     */
    public static <E, T> PageResponse<T> of(
            List<E> rows,
            int limit,
            Function<E, Instant> timestamp,
            Function<E, UUID> id,
            Function<E, T> mapper) {
        boolean hasNext = rows.size() > limit;
        List<E> page = hasNext ? rows.subList(0, limit) : rows;
        String nextCursor = null;

        if (hasNext) {
            E last = page.getLast();
            nextCursor = new KeysetCursor(timestamp.apply(last), id.apply(last)).encode();
        }

        return PageResponse.keyset(page.stream().map(mapper).toList(), limit, nextCursor);
    }
}
