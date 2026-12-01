// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Sends a test email through a provider. */
@Schema(description = "Test email recipient")
public record ProviderTestRequest(
        @Schema(example = "me@example.com") @NotBlank @Email @Size(max = 320) String to) {}
