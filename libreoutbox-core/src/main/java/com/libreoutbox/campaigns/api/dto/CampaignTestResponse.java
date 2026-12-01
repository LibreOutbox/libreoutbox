// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Outcomes of a campaign test send, one per address. */
@Schema(description = "Outcomes of a campaign test send, one per address")
public record CampaignTestResponse(List<CampaignTestResultResponse> results) {}
