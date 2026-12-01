// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import com.libreoutbox.providers.model.SmtpSecurity;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** SMTP settings without the password. */
@Schema(description = "SMTP settings; the password is never returned")
public record SmtpSettingsResponse(
        String host,
        int port,
        @Nullable SmtpSecurity security,
        @Nullable String username,
        @Schema(description = "Whether a password is stored") boolean passwordConfigured) {}
