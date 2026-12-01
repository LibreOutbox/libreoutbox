// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** The workspace's default open and click tracking per template category. */
@Schema(
        description =
                "Whether opens and clicks are tracked by default, per template category. A"
                        + " transactional send can override them (tracking); test sends are never"
                        + " tracked. Who tracks (LibreOutbox or the provider) is the provider's"
                        + " trackingSource.")
public record TrackingSettingsResponse(
        @Schema(example = "true") boolean marketingOpens,
        @Schema(example = "true") boolean marketingClicks,
        @Schema(example = "true") boolean transactionalOpens,
        @Schema(
                        example = "false",
                        description =
                                "Off by default: rewriting password-reset and sign-in links lets"
                                        + " link scanners open one-time links")
                boolean transactionalClicks) {}
