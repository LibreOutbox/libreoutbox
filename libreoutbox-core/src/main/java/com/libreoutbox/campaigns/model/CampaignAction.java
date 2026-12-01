// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.model;

/** Lifecycle actions and the statuses they are allowed in. */
public enum CampaignAction {
    EDIT,
    DELETE,
    LAUNCH,
    PAUSE,
    RESUME,
    CANCEL;

    public boolean allowedIn(CampaignStatus status) {
        return switch (this) {
            case EDIT -> status == CampaignStatus.DRAFT || status == CampaignStatus.SCHEDULED;
            case DELETE, LAUNCH -> status == CampaignStatus.DRAFT;
            case PAUSE -> status == CampaignStatus.SENDING;
            case RESUME -> status == CampaignStatus.PAUSED;
            case CANCEL ->
                    status == CampaignStatus.SCHEDULED
                            || status == CampaignStatus.SENDING
                            || status == CampaignStatus.PAUSED;
        };
    }
}
