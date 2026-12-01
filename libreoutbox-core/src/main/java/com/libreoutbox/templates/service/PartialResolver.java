// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.templates.entity.Partial;
import com.libreoutbox.templates.model.ResolvedPartial;
import com.libreoutbox.templates.repository.PartialRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Collects the current revisions of the partials a template or partial uses, transitively, from its
 * own workspace only: one query per level of the partial graph, following the direct references
 * stored with each partial. Bounded to just over the renderer's limits (100 partials, depth 5), so
 * the renderer reports a graph that is too large or too deep with its own codes.
 */
@Component
@RequiredArgsConstructor
public class PartialResolver {
    /** One more than the renderer accepts, so too many partials are reported, not truncated. */
    static final int MAX_PARTIALS = 101;

    private static final int MAX_LEVELS = 8;

    private final PartialRepository partials;

    /**
     * The partials reachable from {@code names}, by name.
     *
     * @param override a partial to use instead of its stored revision (validating an edit), or
     *     {@code null}
     */
    @Transactional(readOnly = true)
    public Map<String, ResolvedPartial> resolve(
            UUID workspaceId, Collection<String> names, ResolvedPartial override) {
        Map<String, ResolvedPartial> resolved = new LinkedHashMap<>();
        Set<String> frontier = new LinkedHashSet<>(names);

        for (int level = 0; level < MAX_LEVELS && !frontier.isEmpty(); level++) {
            Set<String> next = new LinkedHashSet<>();

            if (override != null && frontier.remove(override.key())) {
                resolved.put(override.key(), override);
                next.addAll(override.references());
            }

            if (!frontier.isEmpty() && resolved.size() < MAX_PARTIALS) {
                for (Partial partial : partials.findByWorkspaceIdAndKeyIn(workspaceId, frontier)) {
                    resolved.put(partial.getKey(), toResolved(partial));
                    next.addAll(references(partial));
                }
            }

            next.removeAll(resolved.keySet());
            frontier = next;
        }

        return resolved;
    }

    private static ResolvedPartial toResolved(Partial partial) {
        return new ResolvedPartial(
                partial.getKey(),
                partial.getCurrentRevisionId(),
                partial.getContent(),
                references(partial));
    }

    private static List<String> references(Partial partial) {
        return partial.getReferencedPartials() == null
                ? List.of()
                : partial.getReferencedPartials();
    }
}
