// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Brevo provider tuning ({@code libreoutbox.providers.brevo.*}).
 *
 * @param baseUrl the API base URL (changed only for tests or a proxy)
 * @param connectTimeout TCP connect timeout
 * @param readTimeout response timeout per request
 * @param concurrency requests in flight per batch (HTTP keep-alive connections are reused)
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.providers.brevo")
public record BrevoProviderProperties(
        @DefaultValue("https://api.brevo.com/v3") @NotNull URI baseUrl,
        @DefaultValue("PT5S") @NotNull Duration connectTimeout,
        @DefaultValue("PT30S") @NotNull Duration readTimeout,
        @DefaultValue("8") @Min(1) @Max(64) int concurrency) {}
