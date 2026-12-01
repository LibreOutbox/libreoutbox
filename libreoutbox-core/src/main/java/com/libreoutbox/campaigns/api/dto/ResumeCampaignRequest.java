// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;

/** Resumes a paused campaign, optionally with new auto-pause thresholds. */
@Schema(description = "Resumes a paused campaign, optionally with new thresholds")
public record ResumeCampaignRequest(@Valid CampaignGuardrailsRequest guardrails) {}
