// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Creates a partial or layout. */
@Schema(description = "A new partial or layout")
public record CreatePartialRequest(
        @Schema(
                        description =
                                "Key used in templates ({{> footer}}, {{#> layout}}); letters,"
                                        + " digits and _ . / -, cannot be changed later",
                        example = "footer")
                @NotBlank
                @Pattern(regexp = PartialLimits.KEY_PATTERN, message = "is not a valid partial key")
                String key,
        @Schema(description = "Human-readable name", example = "Footer")
                @NotBlank
                @Size(max = PartialLimits.NAME)
                String name,
        @Schema(example = "Footer with address and unsubscribe link") @Size(max = 500)
                String description,
        @Schema(
                        example =
                                "<p>{{workspace.name}} · <a href=\"{{unsubscribeUrl}}\">Unsubscribe</a></p>")
                @NotBlank
                @Size(max = PartialLimits.CONTENT)
                String content) {}
