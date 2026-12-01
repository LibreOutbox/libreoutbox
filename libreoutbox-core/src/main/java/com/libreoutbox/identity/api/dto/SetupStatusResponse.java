// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.api.dto;

/**
 * Whether first-run setup is still needed (it then requires the setup code from the server log or
 * {@code LIBREOUTBOX_SETUP_CODE}) and which options the server enables.
 */
public record SetupStatusResponse(boolean setupRequired, boolean signupEnabled) {}
