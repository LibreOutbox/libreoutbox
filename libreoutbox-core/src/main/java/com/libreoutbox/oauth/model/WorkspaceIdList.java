// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** The space-separated workspace ids an approved authorization request stores until redeemed. */
public final class WorkspaceIdList {
    private WorkspaceIdList() {}

    public static String format(Collection<UUID> workspaceIds) {
        return workspaceIds.stream().map(UUID::toString).collect(Collectors.joining(" "));
    }

    public static Set<UUID> parse(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }

        Set<UUID> workspaceIds =
                Arrays.stream(value.trim().split("\\s+", -1))
                        .map(UUID::fromString)
                        .collect(Collectors.toCollection(LinkedHashSet::new));

        return Collections.unmodifiableSet(workspaceIds);
    }
}
