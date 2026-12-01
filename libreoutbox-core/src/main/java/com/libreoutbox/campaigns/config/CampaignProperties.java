// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Campaign dispatch and defaults ({@code libreoutbox.campaigns.*}). The dispatcher runs only when
 * {@code libreoutbox.delivery.enabled} is {@code true}.
 *
 * @param dispatchInterval pause between dispatcher cycles
 * @param claimBatchSize campaigns one instance claims per cycle
 * @param lease how long a claim lasts; an instance stops working on a campaign before its claim
 *     expires, and a crashed instance's claim is taken over after it
 * @param captureBatchSize eligible contacts captured per transaction
 * @param capturePagesPerCycle capture transactions per campaign and cycle
 * @param sendBatchSize recipients dispatched per campaign and cycle, at most
 * @param defaultMaxSendsPerMinute pacing of campaigns that do not set their own
 * @param maxHardBounceRate default auto-pause threshold for hard bounces per submitted message
 * @param maxComplaintRate default auto-pause threshold for complaints per submitted message
 * @param minimumSubmitted default number of submitted messages before the rates are checked
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.campaigns")
public record CampaignProperties(
        @DefaultValue("PT5S") @NotNull Duration dispatchInterval,
        @DefaultValue("10") @Min(1) @Max(100) int claimBatchSize,
        @DefaultValue("PT2M") @NotNull Duration lease,
        @DefaultValue("500") @Min(1) @Max(5000) int captureBatchSize,
        @DefaultValue("20") @Min(1) @Max(1000) int capturePagesPerCycle,
        @DefaultValue("500") @Min(1) @Max(1000) int sendBatchSize,
        @DefaultValue("60") @Min(1) @Max(600000) int defaultMaxSendsPerMinute,
        @DefaultValue("0.05") @DecimalMin("0") @DecimalMax("1") double maxHardBounceRate,
        @DefaultValue("0.003") @DecimalMin("0") @DecimalMax("1") double maxComplaintRate,
        @DefaultValue("100") @Min(1) int minimumSubmitted) {}
