// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * A message (its fields at the top level) with its delivery attempts and lifecycle events, oldest
 * first.
 */
@Schema(description = "A message with its delivery attempts and lifecycle events")
public record MessageDetailResponse(
        @JsonUnwrapped MessageResponse message,
        List<DeliveryAttemptResponse> deliveryAttempts,
        List<MessageEventResponse> events) {}
