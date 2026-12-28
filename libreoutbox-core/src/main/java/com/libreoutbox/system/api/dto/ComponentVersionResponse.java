// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.system.api.dto;

import com.libreoutbox.system.model.SystemComponent;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The running and the latest version of a component. */
@Schema(description = "The running and the latest version of a component")
public record ComponentVersionResponse(
        SystemComponent component,
        @Schema(
                        description =
                                "Versions that are running: several while renderer replicas"
                                        + " differ, none when unknown. Always empty for the"
                                        + " dashboard, which knows its own version",
                        example = "[\"2.4.1\"]")
                List<String> running,
        @Schema(description = "The latest release, or null when unknown", example = "2.5.0")
                @Nullable String latest,
        @Schema(description = "Release notes of the latest release, or null when unknown")
                @Nullable String releaseUrl,
        @Schema(
                        description =
                                "The oldest version without a known security issue: older ones"
                                        + " should be updated soon. Null when none was published")
                @Nullable String minimumSecure) {}
