// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Tracking, unsubscribe headers and retention of messages ({@code libreoutbox.messaging.*}). The
 * delivery queue itself is configured under {@code libreoutbox.delivery.*}.
 *
 * @param clickTracking allow LibreOutbox to rewrite links to count clicks; when {@code false}, no
 *     workspace gets LibreOutbox click tracking (provider-side tracking is unaffected). Whether a
 *     message is tracked is a workspace setting
 * @param openTracking allow LibreOutbox to add its open pixel; when {@code false}, no workspace
 *     gets LibreOutbox open tracking
 * @param transactionalListUnsubscribe also send {@code List-Unsubscribe} headers with transactional
 *     emails (marketing emails always have them)
 * @param maxTrackedLinks links per email that are rewritten (at most 250, which bounds the stored
 *     link list); later links stay untracked
 * @param retentionInterval how often rendered content older than {@code
 *     libreoutbox.delivery.content-retention} is cleared
 * @param retentionBatchSize messages cleared per transaction
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.messaging")
public record MessagingProperties(
        @DefaultValue("true") boolean clickTracking,
        @DefaultValue("true") boolean openTracking,
        @DefaultValue("false") boolean transactionalListUnsubscribe,
        @DefaultValue("200") @Min(0) @Max(250) int maxTrackedLinks,
        @DefaultValue("PT1H") @NotNull Duration retentionInterval,
        @DefaultValue("500") @Min(1) @Max(10000) int retentionBatchSize) {}
