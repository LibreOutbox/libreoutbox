// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.model;

import java.util.UUID;

/**
 * Where messages of a usable provider go, without decrypting anything: used to queue messages.
 *
 * @param id the provider
 * @param type the provider type
 * @param maxSendsPerSecond the provider's own send rate limit or its type's default, or {@code
 *     null} for the server default
 * @param trackingSource who tracks opens and clicks: {@link TrackingSource#PROVIDER} only when the
 *     provider is configured so and its type reports opens and clicks
 */
public record ProviderRoute(
        UUID id, String type, Integer maxSendsPerSecond, TrackingSource trackingSource) {}
