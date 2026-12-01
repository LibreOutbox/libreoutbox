// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import com.libreoutbox.contacts.validation.ContactEmail;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/**
 * The recipient: {@code {"email"}} (the contact is created when unknown) or {@code {"contactId"}}.
 */
@Schema(description = "Exactly one of email (created when unknown) or contactId")
public record MessageRecipientRequest(
        @Schema(example = "ada@example.com") @ContactEmail String email, UUID contactId) {}
