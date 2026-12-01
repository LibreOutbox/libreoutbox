// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.sequences.entity.SequenceVersion;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.repository.SequenceVersionRepository;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Parsed definitions of published versions, so step delegates do not read and parse a version's
 * JSON (up to 256 KB) for every step. Versions are immutable, so entries never go stale; the cache
 * is bounded (least recently used entries are evicted) and keyed by version id, and an entry is
 * only returned for the workspace it belongs to.
 */
@Component
public class SequenceDefinitionCache {
    private final SequenceVersionRepository versions;
    private final Map<UUID, CachedDefinition> entries;

    public SequenceDefinitionCache(
            SequenceVersionRepository versions, LibreOutboxProperties properties) {
        this.versions = versions;
        int capacity = properties.sequences().engine().definitionCacheSize();
        this.entries = Collections.synchronizedMap(new LruMap(capacity));
    }

    /** The definition of the workspace's version; throws when the version does not exist. */
    public SequenceDefinition definition(UUID workspaceId, UUID versionId) {
        CachedDefinition cached = entries.get(versionId);

        if (cached != null && cached.workspaceId().equals(workspaceId)) {
            return cached.definition();
        }

        SequenceVersion version =
                versions.findByIdAndWorkspaceId(versionId, workspaceId)
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "Sequence version missing: " + versionId));
        entries.put(versionId, new CachedDefinition(workspaceId, version.getDefinition()));

        return version.getDefinition();
    }

    private record CachedDefinition(UUID workspaceId, SequenceDefinition definition) {}

    private static final class LruMap extends LinkedHashMap<UUID, CachedDefinition> {
        private final int capacity;

        LruMap(int capacity) {
            super(16, 0.75f, true);
            this.capacity = capacity;
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, CachedDefinition> eldest) {
            return size() > capacity;
        }
    }
}
