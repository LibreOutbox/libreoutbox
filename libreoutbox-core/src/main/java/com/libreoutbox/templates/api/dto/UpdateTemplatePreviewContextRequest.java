// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Replaces a template's preview context.
 *
 * @param contactId a contact of the workspace, or {@code null} for the sample contact
 * @param data sample data: at most 64 KB as JSON, 8 levels and 200 keys; {@code null} clears it
 */
@Schema(description = "The new preview context (replaces the stored one)")
public record UpdateTemplatePreviewContextRequest(
        @Schema(description = "A contact of the workspace; omit for the sample contact")
                @Nullable UUID contactId,
        @Schema(description = "Sample data, at most 64 KB as JSON; omit to clear")
                @Nullable Map<String, Object> data) {}
