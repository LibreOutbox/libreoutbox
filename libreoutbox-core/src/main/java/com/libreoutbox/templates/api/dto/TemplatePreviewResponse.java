// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** A rendered draft. */
@Schema(description = "A rendered template")
public record TemplatePreviewResponse(String subject, String html, @Nullable String text) {}
