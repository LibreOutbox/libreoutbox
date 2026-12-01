// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api.dto;

import com.libreoutbox.contacts.validation.ContactEmail;
import com.libreoutbox.contacts.validation.ExternalId;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** The contact of a manual run: {@code {"id"}}, {@code {"email"}} or {@code {"externalId"}}. */
@Schema(description = "Identifies an existing contact by id, email or externalId")
public record RunContactRequest(
        UUID id,
        @Schema(example = "ada@example.com") @ContactEmail String email,
        @Schema(example = "user-42") @ExternalId String externalId) {}
