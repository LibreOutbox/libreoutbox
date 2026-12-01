// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.spi.identity;

/**
 * A person authenticated by an external identity provider (for example the hosted edition's account
 * service or an OIDC provider). {@code issuer} and {@code subject} together identify the person;
 * the email is only trusted for invitation matching when {@code emailVerified} is true.
 */
public record ExternalIdentity(
        String issuer, String subject, String email, boolean emailVerified, String displayName) {}
