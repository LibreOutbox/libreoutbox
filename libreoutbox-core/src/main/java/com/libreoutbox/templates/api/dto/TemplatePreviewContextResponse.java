// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The shared preview context of a template. */
@Schema(description = "The preview context of a template, shared within the workspace")
public record TemplatePreviewContextResponse(
        UUID templateId,
        @Schema(
                        description =
                                "Contact whose attributes fill previews; null for the sample"
                                        + " contact or when the stored contact no longer exists")
                @Nullable UUID contactId,
        @Schema(description = "Sample data (the template's data variable); empty when not set")
                Map<String, Object> data,
        @Schema(description = "When the context was last saved; null when it was never saved")
                @Nullable Instant updatedAt) {}
