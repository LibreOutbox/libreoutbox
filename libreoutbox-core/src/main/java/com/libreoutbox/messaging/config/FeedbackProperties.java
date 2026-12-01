// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Provider feedback webhooks ({@code libreoutbox.feedback.*}).
 *
 * @param maxBodyBytes largest webhook body accepted (larger calls answer 413)
 * @param requestsPerMinute webhook calls accepted per provider, minute and API node (429 beyond)
 * @param batchSize stored events claimed per batch by the feedback consumer (each is applied in its
 *     own transaction)
 * @param maxAttempts how often an event whose message cannot be found yet is tried again (feedback
 *     can arrive before the send outcome is stored) before it is left unapplied
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.feedback")
public record FeedbackProperties(
        @DefaultValue("1048576") @Min(1024) @Max(16777216) int maxBodyBytes,
        @DefaultValue("1200") @Min(1) int requestsPerMinute,
        @DefaultValue("500") @Min(1) @Max(5000) int batchSize,
        @DefaultValue("8") @Min(1) @Max(30) int maxAttempts) {}
