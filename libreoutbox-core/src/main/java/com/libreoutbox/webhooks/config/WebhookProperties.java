// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Limits of outbound webhook requests ({@code libreoutbox.webhooks.*}). Timeouts are shared with
 * other outbound connections ({@code libreoutbox.network.*}).
 *
 * @param maxPayloadBytes largest JSON body sent to an endpoint
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.webhooks")
public record WebhookProperties(
        @DefaultValue("262144") @Min(1024) @Max(4194304) int maxPayloadBytes) {}
