// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Auto-pause thresholds of a campaign. */
@Schema(description = "Auto-pause thresholds of a campaign")
public record CampaignGuardrailsResponse(
        double maxHardBounceRate, double maxComplaintRate, int minimumSubmitted) {}
