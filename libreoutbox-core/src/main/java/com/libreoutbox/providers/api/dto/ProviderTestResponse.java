// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Outcome of a test email. Error details of the provider are never included. */
@Schema(description = "Outcome of a test email")
public record ProviderTestResponse(
        boolean success,
        @Schema(
                        description = "Stable error code when the test failed",
                        example = "SMTP_AUTHENTICATION_FAILED")
                @Nullable String errorCode,
        @Schema(description = "Safe, human-readable outcome") String message,
        Instant testedAt) {}
