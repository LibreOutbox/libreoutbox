// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Acknowledges a provider webhook call. */
@Schema(description = "Acknowledgement of a provider webhook call")
public record FeedbackReceivedResponse(
        @Schema(description = "New events stored; redelivered events are not counted")
                int accepted) {}
