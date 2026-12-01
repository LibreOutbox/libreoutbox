// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/** What created a message. */
public enum MessageOrigin {
    /** {@code POST /v1/messages}. */
    API,
    /** A sequence {@code SEND_EMAIL} step; {@code originRef} is the run id. */
    SEQUENCE,
    /** A campaign; {@code campaignId} (and usually {@code originRef}) identify it. */
    CAMPAIGN,
    /** A test send of a campaign or template; never tracked. */
    TEST;

    /**
     * Whether opens, clicks and unsubscribes of messages of this origin are tracked. Test copies
     * are not: they get no open pixel, original links and only the inert unsubscribe placeholder.
     */
    public boolean isTracked() {
        return this != TEST;
    }
}
