// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.search.model;

/** The kinds of records the quick search finds. */
public enum SearchHitType {
    CONTACT,
    MESSAGE,
    EVENT,
    CAMPAIGN,
    TEMPLATE,
    SEQUENCE,
    AUDIENCE,
    WEBHOOK
}
