// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.directory;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Read access to user profiles for features that display people (members, audit). */
public interface UserDirectory {
    Map<UUID, UserSummary> findAll(Collection<UUID> userIds);

    Optional<UserSummary> find(UUID userId);

    /** Whether the user exists and the account is active (not disabled). */
    boolean isActive(UUID userId);

    /** A user's public profile. */
    record UserSummary(UUID id, String email, String displayName, boolean emailVerified) {}
}
