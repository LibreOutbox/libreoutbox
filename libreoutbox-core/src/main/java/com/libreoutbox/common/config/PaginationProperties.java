// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Page sizes of the API's list endpoints ({@code libreoutbox.pagination.*}), shared by offset
 * ({@code page}, {@code size}, {@code sort}) and cursor ({@code cursor}, {@code size}) paging. A
 * larger requested size is clamped to {@code maxSize}; a missing or non-positive one uses {@code
 * defaultSize}.
 *
 * @param defaultSize page size when the client sends none
 * @param maxSize largest page size; bounds the rows read and serialized per request
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.pagination")
public record PaginationProperties(
        @DefaultValue("20") @Min(1) @Max(500) int defaultSize,
        @DefaultValue("100") @Min(1) @Max(500) int maxSize) {

    /** The page size to use for a requested size. */
    public int clamp(Integer requested) {
        if (requested == null || requested < 1) {
            return Math.min(defaultSize, maxSize);
        }

        return Math.min(requested, maxSize);
    }
}
