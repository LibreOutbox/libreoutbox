// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.policy;

import com.libreoutbox.common.directory.WorkspaceTracking;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.TrackingMode;
import com.libreoutbox.messaging.model.TrackingOverride;
import com.libreoutbox.providers.model.TrackingSource;
import com.libreoutbox.templates.model.TemplateCategory;

/**
 * Decides, when a message is accepted, whether and by whom its opens and clicks are tracked.
 *
 * <ol>
 *   <li>Test copies are never tracked.
 *   <li>Whether opens (clicks) are tracked at all: the send's override, otherwise the workspace's
 *       default for the template category.
 *   <li>Who tracks: the provider when its tracking source is {@link TrackingSource#PROVIDER} (only
 *       possible for provider types that report opens and clicks), otherwise LibreOutbox, unless
 *       the instance disabled LibreOutbox's pixel or link rewriting ({@code
 *       libreoutbox.messaging.open-tracking} / {@code click-tracking}).
 * </ol>
 *
 * <p>Exactly one source is recorded per message, so an open or click is never counted twice even
 * when a provider tracks on its own as well.
 */
public final class TrackingPolicy {
    private TrackingPolicy() {}

    /**
     * How the opens and the clicks of one message are tracked.
     *
     * @param opens the open tracking mode
     * @param clicks the click tracking mode
     */
    public record Decision(TrackingMode opens, TrackingMode clicks) {
        public static final Decision NONE = new Decision(TrackingMode.NONE, TrackingMode.NONE);
    }

    /**
     * The instance-wide switches of LibreOutbox's own tracking.
     *
     * @param pixel whether LibreOutbox may add its open pixel
     * @param links whether LibreOutbox may rewrite links
     */
    public record InstanceSwitches(boolean pixel, boolean links) {}

    public static Decision decide(
            MessageOrigin origin,
            TemplateCategory category,
            WorkspaceTracking defaults,
            TrackingOverride override,
            TrackingSource source,
            InstanceSwitches instance) {
        if (!origin.isTracked()) {
            return Decision.NONE;
        }

        boolean marketing = category == TemplateCategory.MARKETING;
        boolean opens =
                choose(
                        override.opens(),
                        marketing ? defaults.marketingOpens() : defaults.transactionalOpens());
        boolean clicks =
                choose(
                        override.clicks(),
                        marketing ? defaults.marketingClicks() : defaults.transactionalClicks());

        return new Decision(
                mode(opens, source, instance.pixel()), mode(clicks, source, instance.links()));
    }

    private static boolean choose(Boolean override, boolean fallback) {
        return override != null ? override : fallback;
    }

    private static TrackingMode mode(boolean tracked, TrackingSource source, boolean allowed) {
        if (!tracked) {
            return TrackingMode.NONE;
        }

        if (source == TrackingSource.PROVIDER) {
            return TrackingMode.PROVIDER;
        }

        return allowed ? TrackingMode.LIBREOUTBOX : TrackingMode.NONE;
    }
}
