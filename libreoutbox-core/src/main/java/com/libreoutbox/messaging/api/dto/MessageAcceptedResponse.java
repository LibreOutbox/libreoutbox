// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import com.libreoutbox.messaging.model.MessageStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/** An accepted message: {@code QUEUED}, or {@code SUPPRESSED} when it may not be sent. */
@Schema(description = "An accepted message")
public record MessageAcceptedResponse(UUID id, MessageStatus status) {}
