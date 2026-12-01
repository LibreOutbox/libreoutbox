// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** The reach of an audience definition. */
@Schema(description = "Reach of an audience; matched = eligible + both exclusions")
public record AudienceEstimateResponse(
        @Schema(description = "Contacts satisfying the predicate") long matched,
        @Schema(description = "Matched contacts that may receive marketing email") long eligible,
        @Schema(description = "Matched contacts excluded because they unsubscribed")
                long excludedUnsubscribed,
        @Schema(description = "Matched contacts excluded because their address is suppressed")
                long excludedSuppressed) {}
