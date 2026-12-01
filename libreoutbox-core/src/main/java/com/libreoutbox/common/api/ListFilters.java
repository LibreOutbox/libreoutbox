// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

/**
 * Building blocks of list filters as JPA specifications. Every filter starts with the workspace, so
 * each query is answered from an index that starts with {@code workspace_id}.
 */
public final class ListFilters {
    private ListFilters() {}

    /** Rows of the workspace that match every given filter; null filters are skipped. */
    @SafeVarargs
    public static <T> Specification<T> inWorkspace(
            UUID workspaceId, @Nullable Specification<T>... filters) {
        List<Specification<T>> all = new ArrayList<>();
        all.add((root, query, cb) -> cb.equal(root.get("workspaceId"), workspaceId));

        for (Specification<T> filter : filters) {
            if (filter != null) {
                all.add(filter);
            }
        }

        return Specification.allOf(all);
    }

    /** {@code property = value}, or {@code null} (no filter) when the value is {@code null}. */
    public static <T> @Nullable Specification<T> equalTo(String property, @Nullable Object value) {
        return value == null ? null : (root, query, cb) -> cb.equal(root.get(property), value);
    }

    /**
     * The exact id when the term is a UUID, otherwise a key starting with the term in lower case
     * (keys are lower case); {@code null} (no filter) without a term. Served by the primary key or
     * by the workspace's key index.
     */
    public static <T> @Nullable Specification<T> idOrKeyPrefix(
            @Nullable SearchTerm term, String keyProperty) {
        if (term == null) {
            return null;
        }

        if (term.isUuid()) {
            return (root, query, cb) -> cb.equal(root.get("id"), term.uuid());
        }

        String pattern = SearchTerm.prefixPattern(term.lowerCase());

        return (root, query, cb) -> cb.like(root.get(keyProperty), pattern, SearchTerm.ESCAPE);
    }

    /**
     * The exact id when the term is a UUID, otherwise a mixed-case property (such as a name)
     * starting with the term, ignoring case; {@code null} (no filter) without a term. PostgreSQL
     * serves it from an expression index on {@code lower(property)}.
     */
    public static <T> @Nullable Specification<T> idOrPrefixIgnoringCase(
            @Nullable SearchTerm term, String property) {
        if (term == null) {
            return null;
        }

        if (term.isUuid()) {
            return (root, query, cb) -> cb.equal(root.get("id"), term.uuid());
        }

        String pattern = SearchTerm.prefixPattern(term.lowerCase());

        return (root, query, cb) ->
                cb.like(cb.lower(root.get(property)), pattern, SearchTerm.ESCAPE);
    }
}
