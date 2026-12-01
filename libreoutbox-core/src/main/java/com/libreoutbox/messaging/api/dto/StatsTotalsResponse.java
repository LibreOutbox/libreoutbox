// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Distinct messages per outcome in the period. */
@Schema(description = "Distinct messages per outcome in the period")
public record StatsTotalsResponse(
        long sent,
        @Schema(description = "Equals sent for providers without delivery feedback (SMTP)")
                long delivered,
        @Schema(description = "Opened at least once, including privacy-proxy opens") long opened,
        long clicked,
        long bounced,
        long failed) {}
