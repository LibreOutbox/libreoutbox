// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Operational settings of the Amazon SES provider.
 *
 * @param concurrency concurrent SES requests per node, shared by every SES provider and batch
 * @param connectTimeoutSeconds AWS connection timeout
 * @param requestTimeoutSeconds AWS API call timeout and SNS certificate read timeout
 */
@Validated
@ConfigurationProperties("libreoutbox.providers.aws-ses")
public record AwsSesProviderProperties(
        @DefaultValue("8") @Min(1) @Max(64) int concurrency,
        @DefaultValue("5") @Min(1) @Max(30) int connectTimeoutSeconds,
        @DefaultValue("15") @Min(1) @Max(60) int requestTimeoutSeconds) {}
