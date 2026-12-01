// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/** How the opens or the clicks of one message are tracked, decided when it is accepted. */
public enum TrackingMode {
    /** Not tracked: no pixel or rewritten links, and reported opens or clicks are ignored. */
    NONE,
    /** LibreOutbox's open pixel or click redirects; provider-reported events are ignored. */
    LIBREOUTBOX,
    /** The provider tracks; only its reported events are recorded. */
    PROVIDER;

    /** Whether an event observed by the source is recorded for a message tracked this way. */
    public boolean accepts(EventSource source) {
        return switch (this) {
            case NONE -> false;
            case LIBREOUTBOX -> source == EventSource.LIBREOUTBOX;
            case PROVIDER -> source == EventSource.PROVIDER;
        };
    }
}
