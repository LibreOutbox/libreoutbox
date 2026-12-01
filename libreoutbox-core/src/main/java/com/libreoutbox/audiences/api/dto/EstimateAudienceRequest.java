// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.api.dto;

import com.libreoutbox.common.validation.BoundedJson;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/** Estimates the reach of an (unsaved) audience definition. */
@Schema(description = "An audience definition to estimate")
public record EstimateAudienceRequest(
        @Schema(description = "Predicate over contact.*; {} matches every contact")
                @NotNull
                @BoundedJson
                Map<String, Object> definition) {}
