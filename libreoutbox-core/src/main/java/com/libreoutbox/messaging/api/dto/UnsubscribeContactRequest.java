// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What prompted a contact to unsubscribe. */
@Schema(description = "What prompted the contact to unsubscribe")
public record UnsubscribeContactRequest(
        @Schema(
                        description =
                                "The message that prompted it, such as the {message.id} of your"
                                        + " unsubscribe link. Ignored unless it was sent to this"
                                        + " contact")
                @Nullable UUID messageId) {}
