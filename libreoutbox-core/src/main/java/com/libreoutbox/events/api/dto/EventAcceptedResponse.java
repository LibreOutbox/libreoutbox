// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** An accepted event. */
@Schema(description = "An accepted event")
public record EventAcceptedResponse(
        @Schema(description = "Id of the stored event") UUID id,
        @Schema(description = "The idempotency key (generated when none was sent)") String eventId,
        @Nullable UUID contactId,
        @Schema(description = "Whether the eventId was already stored, so nothing new happened")
                boolean duplicate) {}
