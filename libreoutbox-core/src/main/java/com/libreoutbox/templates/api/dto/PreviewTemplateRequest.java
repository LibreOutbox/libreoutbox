// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import com.libreoutbox.common.validation.BoundedJson;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;
import java.util.UUID;

/** Sample data for rendering a draft. */
@Schema(description = "Sample variables for a preview")
public record PreviewTemplateRequest(
        @Schema(description = "The data variables ({{data.*}})") @BoundedJson
                Map<String, Object> data,
        @Schema(
                        description =
                                "A sample contact ({{contact.*}}), e.g. {\"email\": \"ada@example.com\", \"attributes\": {...}}")
                @BoundedJson
                Map<String, Object> contact,
        @Schema(
                        description =
                                "An existing contact to render for, instead of a sample contact;"
                                        + " requires the contacts:read permission")
                UUID contactId) {}
