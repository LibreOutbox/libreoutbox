// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import com.libreoutbox.common.error.ApiException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * The sort allow-list of one offset-paged list endpoint. Clients may only sort by properties backed
 * by an index that starts with {@code workspace_id}, so every sorted page is an index range scan;
 * {@code id} is appended as a tie-breaker, which keeps pages stable when sort values repeat.
 *
 * @param defaultSort the order when the client sends no {@code sort}
 * @param allowed the entity properties clients may sort by
 */
public record SortPolicy(Sort defaultSort, Set<String> allowed) {
    private static final String ID = "id";

    public SortPolicy {
        allowed = Set.copyOf(allowed);
    }

    /** A policy allowing the given properties, with the default order. */
    public static SortPolicy of(Sort defaultSort, String... allowed) {
        return new SortPolicy(defaultSort, new LinkedHashSet<>(List.of(allowed)));
    }

    /** Newest first by {@code createdAt}, which is also the only sortable property. */
    public static SortPolicy newestFirst(String... allowed) {
        Set<String> properties = new LinkedHashSet<>(List.of(allowed));
        properties.add("createdAt");

        return new SortPolicy(Sort.by(Sort.Direction.DESC, "createdAt"), properties);
    }

    /**
     * The client's page with an allowed sort (or the default one) and the {@code id} tie-breaker.
     *
     * @throws ApiException {@code VALIDATION_FAILED} on field {@code sort} for a property that is
     *     not allowed
     */
    public Pageable apply(Pageable pageable) {
        Sort requested = pageable.getSort();

        for (Sort.Order order : requested) {
            if (!allowed.contains(order.getProperty())) {
                throw ApiException.invalidField(
                        "sort", "INVALID", "must be one of " + String.join(", ", sorted()));
            }
        }

        Sort sort = requested.isSorted() ? requested : defaultSort;

        return PageRequest.of(
                pageable.getPageNumber(), pageable.getPageSize(), withTieBreaker(sort));
    }

    private static Sort withTieBreaker(Sort sort) {
        if (sort.getOrderFor(ID) != null) {
            return sort;
        }

        Sort.Direction direction =
                sort.stream()
                        .reduce((first, second) -> second)
                        .map(Sort.Order::getDirection)
                        .orElse(Sort.Direction.ASC);

        return sort.and(Sort.by(direction, ID));
    }

    private List<String> sorted() {
        List<String> names = new ArrayList<>(allowed);
        names.sort(String::compareTo);

        return names;
    }
}
