// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Response of {@code POST /emails}, and one accepted email of a batch: its id. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ResendSendResponse(String id) {}
