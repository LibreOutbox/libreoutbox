// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api.dto;

import com.libreoutbox.audiences.api.dto.AudienceEstimateResponse;
import com.libreoutbox.campaigns.api.dto.CampaignResponse;
import java.time.Instant;

/**
 * The summary of a campaign launch to show the user before confirming it.
 *
 * @param campaign the draft campaign
 * @param templateName the published marketing template that will be sent
 * @param templateRevision its published revision number (pinned at launch)
 * @param audienceName the audience the campaign sends to
 * @param audience the current estimate; the launch sends to {@code eligible} recipients
 * @param startsAt when sending starts ({@code null}: right after confirmation)
 * @param confirmationToken one-time token for {@code confirm_campaign_launch}
 * @param expiresAt when the token expires
 * @param instructions what the assistant must do next
 */
public record CampaignLaunchPreparation(
        CampaignResponse campaign,
        String templateName,
        Integer templateRevision,
        String audienceName,
        AudienceEstimateResponse audience,
        Instant startsAt,
        String confirmationToken,
        Instant expiresAt,
        String instructions) {}
