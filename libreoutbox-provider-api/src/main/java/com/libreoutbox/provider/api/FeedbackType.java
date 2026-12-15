// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

/** Provider-neutral delivery and engagement feedback. */
public enum FeedbackType {
    /** The receiving server accepted the email. */
    DELIVERED,
    /** The recipient (or a privacy proxy, see {@link FeedbackEvent#automated()}) opened it. */
    OPENED,
    /** The recipient clicked a link tracked by the provider. */
    CLICKED,
    /** The email bounced; see {@link FeedbackEvent#bounceType()}. */
    BOUNCED,
    /** The recipient reported the email as spam. */
    COMPLAINED,
    /** The recipient unsubscribed through a provider-hosted mechanism. */
    UNSUBSCRIBED,
    /** Terminal processing failure after acceptance, unrelated to recipient suppression. */
    REJECTED,
    /** Delivery is temporarily delayed; the provider keeps retrying. */
    DEFERRED
}
