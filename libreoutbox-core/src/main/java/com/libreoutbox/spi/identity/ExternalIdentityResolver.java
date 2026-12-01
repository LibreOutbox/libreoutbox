// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.identity;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;

/**
 * Authenticates requests with credentials issued outside LibreOutbox. Every resolver bean is
 * consulted after API keys and before built-in sessions. Return empty when the request carries no
 * credential this resolver understands; throw {@code AuthenticationException} when it carries an
 * invalid one. LibreOutbox links the identity to a local user (created on first sight) and applies
 * its own workspace roles and permissions.
 */
public interface ExternalIdentityResolver {
    Optional<ExternalIdentity> resolve(HttpServletRequest request);
}
