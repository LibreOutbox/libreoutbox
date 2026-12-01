// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Contact and suppression settings ({@code libreoutbox.contacts.*}).
 *
 * @param softBounceThreshold soft bounces of an address after which it is suppressed
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.contacts")
public record ContactProperties(@DefaultValue("5") @Min(1) @Max(100) int softBounceThreshold) {}
