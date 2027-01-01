// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import com.libreoutbox.providers.model.TrackingSource;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * Creates a provider. Provider settings go in {@code settings} (see {@code GET
 * /v1/providers/types}); for SMTP the {@code smtp} object is an equivalent shortcut.
 */
@Schema(description = "A new provider")
public record CreateProviderRequest(
        @Schema(example = "Main SMTP") @NotBlank @Size(max = 100) String name,
        @Schema(example = "SMTP", description = "Provider type, see GET /v1/providers/types")
                @NotNull
                @Pattern(regexp = "[A-Z][A-Z0-9_]{0,19}")
                String type,
        @Schema(example = "hello@example.com") @NotBlank @Email @Size(max = 320) String fromEmail,
        @Schema(example = "Example")
                @Size(max = 100)
                @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters")
                String fromName,
        @Schema(example = "support@example.com") @Email @Size(max = 320) String replyTo,
        @Valid SmtpSettingsRequest smtp,
        @Schema(
                        description = "Provider settings; secret settings are write-only",
                        example = "{\"apiKey\": \"xkeysib-...\"}")
                @Size(max = 50)
                Map<String, Object> settings,
        @Schema(
                        description =
                                "Send rate limit of this provider; null uses the default of its type or server")
                @Min(1)
                @Max(100000)
                Integer maxSendsPerSecond,
        @Schema(
                        description =
                                "Who tracks opens and clicks (defaults to defaultTrackingSource of the type). PROVIDER is only"
                                        + " allowed for types with engagementFeedback:"
                                        + " LibreOutbox then adds no pixel, keeps links unchanged"
                                        + " and records the opens and clicks the provider reports;"
                                        + " tracking must be enabled in the provider account. With"
                                        + " LIBREOUTBOX, opens and clicks the provider reports are"
                                        + " ignored. SES applies both switches automatically."
                                        + " Brevo and Resend require account-level configuration.")
                TrackingSource trackingSource) {

    /** Hides secret settings. */
    @Override
    public String toString() {
        return "CreateProviderRequest[name=" + name + ", type=" + type + "]";
    }
}
