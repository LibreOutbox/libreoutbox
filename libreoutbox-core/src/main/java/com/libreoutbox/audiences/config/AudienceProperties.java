// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Audience evaluation settings ({@code libreoutbox.audiences.*}).
 *
 * @param scanBatchSize contacts loaded per query while evaluating an audience
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.audiences")
public record AudienceProperties(@DefaultValue("500") @Min(10) @Max(5000) int scanBatchSize) {}
