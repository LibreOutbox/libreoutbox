// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.security;

import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Spring Security authentication carrying a {@link LibreOutboxPrincipal}. */
public final class PrincipalAuthentication extends AbstractAuthenticationToken {
    private static final long serialVersionUID = 1L;

    private final transient LibreOutboxPrincipal principal;

    public PrincipalAuthentication(LibreOutboxPrincipal principal) {
        super(List.of(new SimpleGrantedAuthority("ROLE_" + principal.type().name())));
        this.principal = principal;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public LibreOutboxPrincipal getPrincipal() {
        return principal;
    }
}
