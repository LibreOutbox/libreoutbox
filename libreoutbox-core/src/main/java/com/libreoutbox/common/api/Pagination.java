// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Builds bounded page requests from client parameters. */
public final class Pagination {
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    private Pagination() {}

    /** Clamps the page to be non-negative and the size to {@code 1..MAX_SIZE}. */
    public static Pageable of(Integer page, Integer size, Sort sort) {
        int safePage = page == null ? 0 : Math.max(0, page);
        int safeSize = size == null ? DEFAULT_SIZE : Math.clamp(size, 1, MAX_SIZE);

        return PageRequest.of(safePage, safeSize, sort);
    }

    public static Pageable newestFirst(Integer page, Integer size) {
        return of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}
