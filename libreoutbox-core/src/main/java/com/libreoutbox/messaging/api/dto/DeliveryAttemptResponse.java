// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import com.libreoutbox.messaging.model.AttemptOutcome;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** One submission attempt. */
@Schema(description = "A delivery attempt")
public record DeliveryAttemptResponse(
        int attempt, AttemptOutcome outcome, @Nullable String errorCode, Instant createdAt) {}
