// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.providers;

import java.util.UUID;

/**
 * Decides which provider types a workspace may configure (for example, a free hosted tier may
 * require bring-your-own-key providers only). The default allows every type the server supports.
 */
public interface ProviderTypePolicy {
    boolean allows(UUID workspaceId, String providerType);
}
