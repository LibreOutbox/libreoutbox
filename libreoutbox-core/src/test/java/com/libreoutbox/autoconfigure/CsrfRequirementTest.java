// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

class CsrfRequirementTest {
    @ParameterizedTest
    @CsvSource(
            nullValues = "-",
            value = {
                "GET, /api/v1/contacts, -, -, false, false",
                "POST, /api/v1/contacts, -, -, false, false",
                "POST, /api/v1/contacts, LO_SESSION=s, -, false, true",
                "POST, /api/v1/contacts, -, Bearer lo_key, false, false",
                "POST, /api/v1/contacts, LO_SESSION=s, Bearer lo_key, false, false",
                "POST, /api/v1/contacts, -, Basic dXNlcjpwdw==, false, true",
                "POST, /api/v1/contacts, -, -, true, true",
                "POST, /api/v1/auth/login, -, -, false, true",
                "POST, /api/v1/setup/claim, -, -, false, true",
                "POST, /api/v1/invitations/register, -, -, false, true",
                "DELETE, /api/v1/contacts/1, -, -, false, false"
            })
    void given_request_when_matchingCsrfRequirement_then_onlyAmbientOrSignInRequestsNeedAToken(
            String method,
            String path,
            String cookie,
            String authorization,
            boolean externalIdentities,
            boolean expected) {
        // GIVEN
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);

        if (cookie != null) {
            request.addHeader("Cookie", cookie);
        }

        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }

        // WHEN
        boolean required = SecurityConfiguration.csrfRequired(externalIdentities).matches(request);

        // THEN
        assertThat(required).isEqualTo(expected);
    }
}
