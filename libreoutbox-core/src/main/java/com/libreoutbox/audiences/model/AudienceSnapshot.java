// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.model;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** An immutable view of an audience for other features (campaigns, scheduled sequences). */
public record AudienceSnapshot(
        UUID id,
        UUID workspaceId,
        String key,
        String name,
        Map<String, Object> definition,
        Instant archivedAt) {

    public AudienceSnapshot {
        definition = Collections.unmodifiableMap(new LinkedHashMap<>(definition));
    }
}
