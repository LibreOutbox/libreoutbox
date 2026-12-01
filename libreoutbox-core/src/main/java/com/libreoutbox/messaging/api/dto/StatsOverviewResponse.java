// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** Sending statistics of the last days (UTC). */
@Schema(description = "Sending statistics of the selected period")
public record StatsOverviewResponse(
        StatsTotalsResponse totals,
        @Schema(description = "Contacts in the workspace") long contacts,
        @Schema(description = "Active sequences") long activeSequences,
        @Schema(description = "One entry per UTC day, oldest first")
                List<StatsDayResponse> series) {}
