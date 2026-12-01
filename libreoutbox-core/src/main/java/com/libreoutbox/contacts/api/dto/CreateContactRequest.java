// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.api.dto;

import com.libreoutbox.contacts.validation.ContactAttributes;
import com.libreoutbox.contacts.validation.ContactEmail;
import com.libreoutbox.contacts.validation.ExternalId;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;

/** Creates a contact. */
@Schema(description = "A new contact")
public record CreateContactRequest(
        @Schema(example = "ada@example.com", maxLength = 320) @NotBlank @ContactEmail String email,
        @Schema(example = "user-42", maxLength = 255) @ExternalId String externalId,
        @Schema(
                        description =
                                "Marketing consent; defaults to false. Set true only when the person agreed to"
                                        + " receive marketing email")
                Boolean subscribed,
        @Schema(
                        description =
                                "Custom attributes; keys are 1-64 letters, digits, '_' or '-'",
                        example = "{\"firstName\": \"Ada\", \"plan\": \"pro\"}")
                @ContactAttributes
                Map<String, Object> attributes) {}
