// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** A variable path a template can insert, with its JSON type (never its value). */
@Schema(description = "An insertable variable path and its type")
public record TemplateVariableResponse(
        @Schema(description = "Dotted path, such as contact.attributes.firstName") String path,
        @Schema(description = "The JSON type name of the value, such as string or object")
                String type) {}
