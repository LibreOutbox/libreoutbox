// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.policy;

import com.libreoutbox.campaigns.model.CampaignAction;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.common.error.ApiException;
import java.util.Locale;

/** The campaign state machine: which lifecycle action is allowed in which status. */
public final class CampaignLifecyclePolicy {
    private CampaignLifecyclePolicy() {}

    public static boolean allows(CampaignStatus status, CampaignAction action) {
        return action.allowedIn(status);
    }

    /**
     * Requires the action to be allowed.
     *
     * @throws ApiException {@code CONFLICT} when the action is not allowed in the status
     */
    public static void require(CampaignStatus status, CampaignAction action) {
        if (!allows(status, action)) {
            throw ApiException.conflict(
                    "A "
                            + status.name().toLowerCase(Locale.ROOT)
                            + " campaign cannot "
                            + action.name().toLowerCase(Locale.ROOT)
                            + ".");
        }
    }
}
