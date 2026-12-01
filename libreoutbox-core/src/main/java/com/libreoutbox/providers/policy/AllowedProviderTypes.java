// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.policy;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.providers.provider.EmailProviders;
import com.libreoutbox.spi.providers.ProviderTypePolicy;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Which provider types a workspace may use: types whose provider module is installed (the
 * development-only console provider only registers when the server enables it), subject to the
 * edition's {@link ProviderTypePolicy}.
 */
@Component
public class AllowedProviderTypes {
    private final EmailProviders providers;
    private final ProviderTypePolicy editionPolicy;

    public AllowedProviderTypes(EmailProviders providers, ProviderTypePolicy editionPolicy) {
        this.providers = providers;
        this.editionPolicy = editionPolicy;
    }

    public boolean allows(UUID workspaceId, String type) {
        return providers.has(type) && editionPolicy.allows(workspaceId, type);
    }

    /** Fails with a field error on {@code type} when the type is not allowed. */
    public void requireAllowed(UUID workspaceId, String type) {
        if (!allows(workspaceId, type)) {
            throw ApiException.invalidField(
                    "type", "NOT_ALLOWED", "is not allowed for this workspace or server");
        }
    }
}
