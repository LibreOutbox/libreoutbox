// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import java.util.UUID;

/**
 * Seam for the sequences feature: the number of active sequences shown in the stats overview.
 * Declare one bean implementing it; without one the overview reports {@code 0}.
 */
@FunctionalInterface
public interface ActiveSequenceCount {
    long activeSequences(UUID workspaceId);
}
