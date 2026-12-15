// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import com.libreoutbox.providers.model.TrackingSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** A provider type the workspace can configure, with its settings. */
@Schema(description = "An email provider type and its provider settings")
public record ProviderTypeResponse(
        @Schema(example = "BREVO") String type,
        @Schema(example = "Brevo") String displayName,
        @Schema(description = "Only for local development") boolean developmentOnly,
        @Schema(description = "Reports deliveries through feedback") boolean deliveryFeedback,
        @Schema(description = "Accepts feedback webhooks") boolean feedbackSupported,
        @Schema(
                        description =
                                "Tracks opens and clicks itself and reports them; only then can a"
                                        + " provider use trackingSource PROVIDER")
                boolean engagementFeedback,
        @Schema(
                        description =
                                "Tracking source used when creating a provider without an explicit choice")
                TrackingSource defaultTrackingSource,
        List<ProviderSettingResponse> settings) {}
