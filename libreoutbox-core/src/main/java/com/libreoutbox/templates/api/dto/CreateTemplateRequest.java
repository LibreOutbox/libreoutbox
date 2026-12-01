// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import com.libreoutbox.common.validation.ResourceKey;
import com.libreoutbox.templates.model.TemplateCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Creates a template draft. Limits: subject and preheader 1 KB, HTML 512 KB, text 256 KB. */
@Schema(description = "A new template")
public record CreateTemplateRequest(
        @Schema(example = "welcome") @NotBlank @ResourceKey String key,
        @Schema(example = "Welcome") @NotBlank @Size(max = 100) String name,
        @Schema(example = "TRANSACTIONAL") @NotNull TemplateCategory category,
        @Schema(example = "Welcome, {{contact.attributes.firstName}}!")
                @NotBlank
                @Size(max = TemplateLimits.SUBJECT)
                String subject,
        @Schema(example = "Glad you're here") @Size(max = TemplateLimits.PREHEADER)
                String preheader,
        @Schema(example = "<p>Hi {{contact.attributes.firstName}}</p>")
                @NotBlank
                @Size(max = TemplateLimits.HTML)
                String html,
        @Schema(description = "Plain-text part; derived from the HTML when empty")
                @Size(max = TemplateLimits.TEXT)
                String text) {}
