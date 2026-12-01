// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

import java.util.List;

/**
 * Validated client metadata (RFC 7591 section 2) from a client ID metadata document. Only public
 * clients exist: they authenticate with PKCE, never a secret.
 */
public record ClientMetadata(
        String clientName,
        String clientUri,
        String logoUri,
        List<String> redirectUris,
        String softwareId,
        String softwareVersion) {}
