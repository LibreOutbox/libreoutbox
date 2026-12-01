// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.Role;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OAuthScopesTest {

    @Test
    void given_mixedScopeString_when_parse_then_unknownAndHumanOnlyAreDropped() {
        // GIVEN
        String scope = "contacts:read  offline_access openid members:manage campaigns:launch";

        // WHEN
        Set<Permission> parsed = OAuthScopes.parse(scope);

        // THEN
        assertThat(parsed)
                .containsExactlyInAnyOrder(Permission.CONTACTS_READ, Permission.CAMPAIGNS_LAUNCH);
        assertThat(OAuthScopes.parse(null)).isEmpty();
        assertThat(OAuthScopes.format(parsed)).isEqualTo("campaigns:launch contacts:read");
    }

    @Test
    void given_humanOnlyValue_when_parseStrict_then_empty() {
        // GIVEN
        // WHEN
        var strict = OAuthScopes.parseStrict(List.of("contacts:read", "api-keys:manage"));

        // THEN
        assertThat(strict).isEmpty();
        assertThat(OAuthScopes.parseStrict(List.of("contacts:read")))
                .contains(Set.of(Permission.CONTACTS_READ));
        assertThat(OAuthScopes.supportedValues())
                .doesNotContain("members:manage", "workspace:delete");
    }

    @Test
    void given_viewer_when_grantable_then_onlyReadScopesRemain() {
        // GIVEN
        Set<Permission> requested = Set.of(Permission.CONTACTS_READ, Permission.CONTACTS_WRITE);

        // WHEN
        Set<Permission> grantable = OAuthScopes.grantable(Role.VIEWER, requested);

        // THEN
        assertThat(grantable).containsExactly(Permission.CONTACTS_READ);
        assertThat(OAuthScopes.describe(Permission.CONTACTS_WRITE))
                .isEqualTo("Create, change and delete contacts");
        assertThat(OAuthScopes.describe(Permission.MESSAGES_SEND)).isEqualTo("Send messages");
    }
}
