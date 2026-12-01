// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.identity.api.dto;

import com.libreoutbox.common.validation.TimeZoneId;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** First-run setup: the owner account and the first workspace. */
public record SetupRequest(
        @NotBlank @Email @Size(max = 320) String email,
        @NotBlank @Size(min = 12, max = 128) String password,
        @NotBlank @Size(max = 100) String displayName,
        @NotBlank @Size(max = 100) String workspaceName,
        @TimeZoneId String timezone,
        @NotBlank @Size(max = 64) String setupCode) {
    @Override
    public String toString() {
        return "SetupRequest[email=" + email + ", workspaceName=" + workspaceName + "]";
    }
}
