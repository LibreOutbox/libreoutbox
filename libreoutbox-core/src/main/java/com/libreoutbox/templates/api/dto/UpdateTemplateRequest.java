// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import com.libreoutbox.common.validation.ResourceKey;
import com.libreoutbox.templates.model.TemplateCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Partial update of a template draft: {@code null} fields are unchanged; an empty preheader or text
 * clears it.
 */
@Schema(description = "Partial update of a template draft")
public record UpdateTemplateRequest(
        @ResourceKey String key,
        @Size(min = 1, max = 100) @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank")
                String name,
        TemplateCategory category,
        @Size(min = 1, max = TemplateLimits.SUBJECT)
                @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank")
                String subject,
        @Size(max = TemplateLimits.PREHEADER) String preheader,
        @Size(min = 1, max = TemplateLimits.HTML)
                @Pattern(regexp = "(?s).*\\S.*", message = "must not be blank")
                String html,
        @Size(max = TemplateLimits.TEXT) String text) {}
