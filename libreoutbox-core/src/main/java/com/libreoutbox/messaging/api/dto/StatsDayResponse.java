// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/** Distinct messages sent, opened and clicked on one UTC day. */
@Schema(description = "Distinct messages sent, opened and clicked on one UTC day")
public record StatsDayResponse(LocalDate date, long sent, long opened, long clicked) {}
