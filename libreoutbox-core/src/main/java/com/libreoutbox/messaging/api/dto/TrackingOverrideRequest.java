// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Per-send override of the workspace's open and click tracking defaults. */
@Schema(
        description =
                "Overrides the workspace's tracking defaults for this email; an omitted field keeps"
                        + " the default. Whether LibreOutbox or the provider tracks follows the"
                        + " provider's trackingSource.")
public record TrackingOverrideRequest(
        @Schema(description = "Track opens") @Nullable Boolean opens,
        @Schema(
                        description =
                                "Track clicks. Leave off for emails with one-time links (password"
                                        + " resets, sign-in links): rewritten links can be"
                                        + " opened by link scanners")
                @Nullable Boolean clicks) {}
