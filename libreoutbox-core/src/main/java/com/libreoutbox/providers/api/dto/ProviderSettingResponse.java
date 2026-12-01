// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** One provider setting of a provider type. */
@Schema(description = "A provider setting")
public record ProviderSettingResponse(
        @Schema(example = "apiKey") String name,
        @Schema(example = "API key") String label,
        @Schema(
                        example = "STRING",
                        allowableValues = {"STRING", "HOSTNAME", "INTEGER", "BOOLEAN", "ENUM"})
                String type,
        boolean required,
        @Schema(description = "Write-only; never returned") boolean secret,
        int maxLength,
        @Nullable Long min,
        @Nullable Long max,
        List<String> allowedValues,
        @Nullable Object defaultValue,
        @Nullable String description) {}
