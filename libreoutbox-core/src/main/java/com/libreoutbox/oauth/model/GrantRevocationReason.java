// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

/** Why a grant stopped working. */
public enum GrantRevocationReason {
    /** The user revoked their own grant. */
    USER,
    /** A workspace administrator revoked it. */
    ADMIN,
    /** The client revoked a token (RFC 7009). */
    CLIENT,
    /** A rotated refresh token was presented again, which indicates theft. */
    REFRESH_TOKEN_REUSE,
    /** A redeemed authorization code was presented again. */
    CODE_REUSE
}
