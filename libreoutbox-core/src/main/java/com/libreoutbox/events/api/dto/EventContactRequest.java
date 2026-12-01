// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.api.dto;

import com.libreoutbox.contacts.validation.ContactEmail;
import com.libreoutbox.contacts.validation.ExternalId;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/**
 * The contact of an event: {@code {"email"}}, {@code {"externalId"}}, {@code {"email",
 * "externalId"}} or {@code {"id"}}. Unknown contacts are created when an email is given.
 */
@Schema(description = "Identifies the contact by email, externalId (with optional email) or id")
public record EventContactRequest(
        UUID id,
        @Schema(example = "ada@example.com") @ContactEmail String email,
        @Schema(example = "user-42") @ExternalId String externalId) {}
