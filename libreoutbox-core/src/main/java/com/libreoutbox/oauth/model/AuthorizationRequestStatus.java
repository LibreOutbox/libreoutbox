// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

/** Lifecycle of an authorization request: waiting for the user, decided, code redeemed. */
public enum AuthorizationRequestStatus {
    PENDING,
    APPROVED,
    DENIED,
    EXCHANGED
}
