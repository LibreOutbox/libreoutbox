// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.api.dto;

import com.libreoutbox.common.validation.BoundedJson;
import com.libreoutbox.common.validation.ResourceKey;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

/** Creates an audience. */
@Schema(description = "A new audience")
public record CreateAudienceRequest(
        @Schema(example = "pro-customers") @NotBlank @ResourceKey String key,
        @Schema(example = "Pro customers") @NotBlank @Size(max = 100) String name,
        @Size(max = 1000) String description,
        @Schema(
                        description = "Predicate over contact.*; {} matches every contact",
                        example =
                                "{\"path\": \"contact.attributes.plan\", \"op\": \"eq\","
                                        + " \"value\": \"pro\"}")
                @NotNull
                @BoundedJson
                Map<String, Object> definition) {}
