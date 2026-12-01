// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Partial update of the tracking defaults; null fields are left unchanged. */
@Schema(description = "Changed tracking defaults; omitted fields are unchanged")
public record UpdateTrackingSettingsRequest(
        @Nullable Boolean marketingOpens,
        @Nullable Boolean marketingClicks,
        @Nullable Boolean transactionalOpens,
        @Nullable Boolean transactionalClicks) {}
