// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import com.libreoutbox.messaging.model.EventSource;
import com.libreoutbox.messaging.model.MessageEventType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** A lifecycle or engagement event of a message. */
@Schema(description = "A message event")
public record MessageEventResponse(
        MessageEventType type,
        @Schema(description = "Whether a privacy proxy (not a person) fetched the open pixel")
                boolean automated,
        @Schema(description = "The clicked link without query string") @Nullable String url,
        Instant occurredAt,
        @Schema(
                        description =
                                "Who observed the event: LIBREOUTBOX (acceptance, sending, open"
                                        + " pixel, click redirect, unsubscribe page) or PROVIDER"
                                        + " (provider feedback)")
                EventSource source) {}
