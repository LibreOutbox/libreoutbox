// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.model;

/**
 * Who tracks opens and clicks of emails sent through a provider. Only provider types that report
 * opens and clicks themselves ({@code ProviderDescriptor#engagementFeedback()}) can use {@link
 * #PROVIDER}; all others always use {@link #LIBREOUTBOX}. Exactly one source counts, so opens and
 * clicks are never counted twice.
 */
public enum TrackingSource {
    /**
     * LibreOutbox adds its open pixel and rewrites links; opens and clicks the provider reports are
     * ignored.
     */
    LIBREOUTBOX,
    /**
     * The provider tracks (in its own account settings); LibreOutbox adds no pixel, keeps links
     * unchanged and records the opens and clicks the provider reports.
     */
    PROVIDER
}
