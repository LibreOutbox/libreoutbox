// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/**
 * What the precomputed message counters count. Engagement metrics count distinct messages (the
 * first open or click of each), like the reports always did.
 */
public enum CounterMetric {
    ACCEPTED,
    SENT,
    DELIVERED,
    FAILED,
    SUPPRESSED,
    CANCELLED,
    OPENED,
    HUMAN_OPENED,
    CLICKED,
    BOUNCED,
    COMPLAINED,
    UNSUBSCRIBED
}
