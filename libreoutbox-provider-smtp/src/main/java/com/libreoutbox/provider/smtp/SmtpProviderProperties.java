// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * SMTP provider tuning ({@code libreoutbox.providers.smtp.*}).
 *
 * @param connectTimeout TCP connect timeout
 * @param readTimeout socket read and write timeout
 * @param maxConnectionsPerProvider open SMTP sessions per provider and node; a batch is sent over
 *     up to this many sessions in parallel (most servers limit concurrent sessions per account,
 *     typically to 5 to 10)
 * @param maxMessagesPerSession messages sent over one session before it is closed (servers often
 *     limit messages per session)
 * @param idleTimeout how long an idle session is kept open for the next batch
 * @param borrowTimeout how long a batch waits for a free session before failing temporarily
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.providers.smtp")
public record SmtpProviderProperties(
        @DefaultValue("PT10S") @NotNull Duration connectTimeout,
        @DefaultValue("PT30S") @NotNull Duration readTimeout,
        @DefaultValue("4") @Min(1) @Max(32) int maxConnectionsPerProvider,
        @DefaultValue("100") @Min(1) @Max(10000) int maxMessagesPerSession,
        @DefaultValue("PT30S") @NotNull Duration idleTimeout,
        @DefaultValue("PT30S") @NotNull Duration borrowTimeout) {}
