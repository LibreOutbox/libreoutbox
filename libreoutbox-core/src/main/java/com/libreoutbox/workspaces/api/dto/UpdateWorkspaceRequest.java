// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api.dto;

import com.libreoutbox.common.validation.TimeZoneId;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** Partial update of a workspace; null fields are left unchanged. */
public record UpdateWorkspaceRequest(
        @Size(min = 1, max = 100) @Pattern(regexp = ".*\\S.*", message = "must not be blank")
                String name,
        @TimeZoneId String timezone,
        @Schema(description = "Changed open and click tracking defaults")
                @Nullable UpdateTrackingSettingsRequest tracking,
        @Schema(
                        description =
                                "Changed email link templates; omitted fields are unchanged, null"
                                        + " or an empty string resets one to its default")
                @Valid
                @Nullable UpdateEmailLinksRequest links) {}
