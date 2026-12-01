// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.api.dto;

import com.libreoutbox.contacts.model.SuppressionReason;
import com.libreoutbox.contacts.validation.ContactEmail;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Suppresses an address. */
@Schema(description = "Suppresses an address")
public record CreateSuppressionRequest(
        @Schema(example = "ada@example.com", maxLength = 320) @NotBlank @ContactEmail String email,
        @Schema(example = "MANUAL") @NotNull SuppressionReason reason) {}
