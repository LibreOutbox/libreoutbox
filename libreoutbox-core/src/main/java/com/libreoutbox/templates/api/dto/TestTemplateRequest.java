// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api.dto;

import com.libreoutbox.common.validation.BoundedJson;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;

/** Sends the rendered draft to one address through the workspace's default provider. */
@Schema(description = "A test send of a template draft")
public record TestTemplateRequest(
        @Schema(example = "me@example.com") @NotBlank @Email @Size(max = 320) String to,
        @Schema(description = "The data variables ({{data.*}})") @BoundedJson
                Map<String, Object> data,
        @Schema(description = "A sample contact ({{contact.*}})") @BoundedJson
                Map<String, Object> contact,
        @Schema(
                        description =
                                "An existing contact to render for, instead of a sample contact;"
                                        + " requires the contacts:read permission")
                UUID contactId) {}
