// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import com.libreoutbox.providers.model.SmtpSecurity;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * SMTP settings. On create, host, port and security are required. On update every field is
 * optional: {@code null} keeps the stored value, and an empty username or password clears it.
 */
@Schema(description = "SMTP settings; the password is write-only")
public record SmtpSettingsRequest(
        @Schema(example = "smtp.example.com") @Size(max = 253) String host,
        @Schema(example = "587") @Min(1) @Max(65535) Integer port,
        @Schema(example = "STARTTLS") SmtpSecurity security,
        @Schema(example = "apikey")
                @Size(max = 320)
                @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters")
                String username,
        @Schema(
                        description = "Write-only; empty string clears it",
                        accessMode = Schema.AccessMode.WRITE_ONLY)
                @Size(max = 512)
                String password) {

    @Override
    public String toString() {
        return "SmtpSettingsRequest[host="
                + host
                + ", port="
                + port
                + ", security="
                + security
                + ", username="
                + username
                + "]";
    }
}
