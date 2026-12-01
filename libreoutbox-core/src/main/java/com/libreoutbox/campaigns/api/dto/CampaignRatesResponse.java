// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * Campaign rates with the denominator in each name, rounded to four decimals; null while the
 * denominator is zero.
 */
@Schema(
        description =
                "Rates with the denominator in each name (four decimals); null while the"
                        + " denominator is zero")
public record CampaignRatesResponse(
        @Nullable Double deliveredPerSubmitted,
        @Nullable Double bouncedPerSubmitted,
        @Nullable Double complainedPerSubmitted,
        @Nullable Double openedPerDelivered,
        @Nullable Double clickedPerDelivered,
        @Nullable Double clickedPerOpened,
        @Nullable Double unsubscribedPerDelivered) {}
