// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Resend provider tuning ({@code libreoutbox.providers.resend.*}).
 *
 * @param baseUrl the API base URL (changed only for tests or a proxy)
 * @param connectTimeout TCP connect timeout
 * @param readTimeout response timeout per request
 * @param concurrency requests in flight per batch when every email is its own request
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.providers.resend")
public record ResendProviderProperties(
        @DefaultValue("https://api.resend.com") @NotNull URI baseUrl,
        @DefaultValue("PT5S") @NotNull Duration connectTimeout,
        @DefaultValue("PT20S") @NotNull Duration readTimeout,
        @DefaultValue("8") @Min(1) @Max(64) int concurrency) {}
