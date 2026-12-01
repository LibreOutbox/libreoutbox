// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

import org.jspecify.annotations.Nullable;

/**
 * A workspace's email link templates; {@code null} means LibreOutbox's default link. Stored values
 * have passed {@code EmailLinkTemplateValidator}.
 */
public record EmailLinkTemplates(
        @Nullable String oneClickUnsubscribeUrl,
        @Nullable String unsubscribeUrl,
        @Nullable String openTrackingUrl,
        @Nullable String clickTrackingUrl,
        @Nullable String providerFeedbackUrl) {
    /** No templates: every link is the default. */
    public static final EmailLinkTemplates NONE =
            new EmailLinkTemplates(null, null, null, null, null);

    /** The template of the link, or {@code null} when it is the default. */
    public @Nullable String get(EmailLink link) {
        return switch (link) {
            case ONE_CLICK_UNSUBSCRIBE -> oneClickUnsubscribeUrl;
            case UNSUBSCRIBE -> unsubscribeUrl;
            case OPEN_TRACKING -> openTrackingUrl;
            case CLICK_TRACKING -> clickTrackingUrl;
            case PROVIDER_FEEDBACK -> providerFeedbackUrl;
        };
    }
}
