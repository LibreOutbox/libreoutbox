// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.security;

/** Who is calling: a signed-in person, an API key or an OAuth client acting for a person. */
public enum PrincipalType {
    USER,
    API_KEY,
    OAUTH_CLIENT
}
