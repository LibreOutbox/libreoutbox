// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Slice;

/**
 * A page of results, the one list shape of the API: {@code {items, page: {number, size,
 * totalElements, hasNext, nextCursor}}}. See {@link PageMetadata} for which fields are set.
 */
@Schema(description = "A page of results")
public record PageResponse<T>(List<T> items, PageMetadata page) {

    public PageResponse {
        items = List.copyOf(items);
    }

    /** A counted offset page. */
    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(
                map(page, mapper),
                new PageMetadata(
                        page.getNumber(),
                        page.getSize(),
                        page.getTotalElements(),
                        page.hasNext(),
                        null));
    }

    /** An uncounted offset page (a slice), for tables where counting is too expensive. */
    public static <E, T> PageResponse<T> ofSlice(Slice<E> slice, Function<E, T> mapper) {
        return new PageResponse<>(
                map(slice, mapper),
                new PageMetadata(slice.getNumber(), slice.getSize(), null, slice.hasNext(), null));
    }

    /** A keyset page: the items and the cursor of the next page ({@code null} on the last). */
    public static <T> PageResponse<T> keyset(List<T> items, int size, @Nullable String nextCursor) {
        return new PageResponse<>(
                items, new PageMetadata(null, size, null, nextCursor != null, nextCursor));
    }

    private static <E, T> List<T> map(Slice<E> slice, Function<E, T> mapper) {
        return slice.getContent().stream().map(mapper).toList();
    }
}
