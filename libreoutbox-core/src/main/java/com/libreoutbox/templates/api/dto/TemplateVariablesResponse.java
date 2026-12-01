// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** The variable paths available to a template for a contact and the preview data. */
@Schema(description = "Variable paths available for insertion (paths and types only)")
public record TemplateVariablesResponse(
        @Schema(description = "Paths in a stable order: contact, data, workspace, unsubscribeUrl")
                List<TemplateVariableResponse> variables,
        @Schema(description = "Whether the list was cut at the maximum number of paths")
                boolean truncated) {

    public TemplateVariablesResponse {
        variables = List.copyOf(variables);
    }
}
