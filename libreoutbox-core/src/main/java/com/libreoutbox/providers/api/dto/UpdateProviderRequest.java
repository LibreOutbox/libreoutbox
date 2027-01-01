// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api.dto;

import com.libreoutbox.providers.model.ProviderStatus;
import com.libreoutbox.providers.model.TrackingSource;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * Partial update of a provider: {@code null} fields are unchanged; an empty {@code fromName} or
 * {@code replyTo} clears it. The type cannot change. Settings are merged with the stored ones.
 */
@Schema(description = "Partial update of a provider")
public record UpdateProviderRequest(
        @Size(min = 1, max = 100) @Pattern(regexp = ".*\\S.*", message = "must not be blank")
                String name,
        @Size(min = 1, max = 320) @Email String fromEmail,
        @Size(max = 100)
                @Pattern(regexp = "[^\\p{Cntrl}]*", message = "must not contain control characters")
                String fromName,
        @Size(max = 320) @Email String replyTo,
        ProviderStatus status,
        @Valid SmtpSettingsRequest smtp,
        @Schema(
                        description =
                                "Changed provider settings: a null value removes a setting;"
                                        + " omitted secrets are kept, an empty string clears one")
                @Size(max = 50)
                Map<String, Object> settings,
        @Schema(description = "Send rate limit; 0 returns to the default of its type or server")
                @Min(0)
                @Max(100000)
                Integer maxSendsPerSecond,
        @Schema(
                        description =
                                "Who tracks opens and clicks; PROVIDER only for types with"
                                        + " engagementFeedback. Applies to messages accepted"
                                        + " afterwards")
                TrackingSource trackingSource) {

    /** Hides secret settings. */
    @Override
    public String toString() {
        return "UpdateProviderRequest[name=" + name + ", status=" + status + "]";
    }
}
