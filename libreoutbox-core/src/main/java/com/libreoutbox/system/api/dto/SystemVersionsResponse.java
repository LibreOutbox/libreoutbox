// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The versions of the installation's components. */
@Schema(description = "The versions of the installation's components")
public record SystemVersionsResponse(
        @Schema(
                        description =
                                "Whether this installation reports versions; when false, there are"
                                        + " no components")
                boolean enabled,
        @Schema(description = "Whether the server looks for new releases")
                boolean updateCheckEnabled,
        @Schema(
                        description =
                                "When the latest releases were last fetched, or null when they"
                                        + " never were")
                @Nullable Instant updatesCheckedAt,
        List<ComponentVersionResponse> components) {}
