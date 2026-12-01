// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.api.dto;

import com.libreoutbox.contacts.validation.ContactAttributes;
import com.libreoutbox.contacts.validation.ContactEmail;
import com.libreoutbox.contacts.validation.ExternalIds;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import java.util.Map;

/** Partial update of a contact; absent or null fields are left unchanged. */
@Schema(description = "Partial update of a contact")
public record UpdateContactRequest(
        @Schema(description = "New email address; must stay unique in the workspace") @ContactEmail
                String email,
        @Schema(description = "New external id; an empty string removes it")
                @Pattern(regexp = "|" + ExternalIds.PATTERN, message = ExternalIds.MESSAGE)
                String externalId,
        @Schema(description = "Marketing consent") Boolean subscribed,
        @Schema(
                        description =
                                "Attributes merged per top-level key; a key set to null removes"
                                        + " it")
                @ContactAttributes
                Map<String, Object> attributes) {}
