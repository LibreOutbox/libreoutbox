// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.directory;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Read access to API key names for features that display who acted (audit). */
public interface ApiKeyDirectory {
    /** The workspace's API keys among the ids (revoked ones included), by id; one query. */
    Map<UUID, ApiKeySummary> findAll(UUID workspaceId, Collection<UUID> keyIds);

    /**
     * An API key's display data; never its secret or hash.
     *
     * @param id the key
     * @param name the key's name
     * @param prefix the key's public display prefix (for example {@code lo_AbCdEfG})
     */
    record ApiKeySummary(UUID id, String name, String prefix) {}
}
