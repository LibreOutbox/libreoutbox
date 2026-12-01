// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RoleTest {

    @ParameterizedTest
    @CsvSource({"OWNER, true", "ADMIN, true", "EDITOR, false", "VIEWER, false"})
    void given_role_when_permissions_then_webhookEndpointsAreReadOnlyByThoseWhoManageThem(
            Role role, boolean allowed) {
        // WHEN
        boolean read = role.permissions().contains(Permission.WEBHOOKS_READ);
        boolean manage = role.permissions().contains(Permission.WEBHOOKS_MANAGE);

        // THEN
        assertThat(read).isEqualTo(allowed);
        assertThat(manage).isEqualTo(allowed);
    }
}
