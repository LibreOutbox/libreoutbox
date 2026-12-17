// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

class ApiPathsTest {

    @ParameterizedTest
    @CsvSource({
        "/mcp, true",
        "/mcp/other, true",
        "/mcp/oauth/token, false",
        "/mcp/oauth/authorize, false",
        "/mcp/.well-known/oauth-protected-resource, false",
        "/mcpx, false",
        "/api/v1/contacts, false",
        "/.well-known/oauth-protected-resource/mcp, false"
    })
    void given_path_when_isMcp_then_onlyTheMcpEndpointMatches(String path, boolean expected) {
        // GIVEN
        var request = new MockHttpServletRequest("POST", path);

        // WHEN
        boolean mcp = ApiPaths.isMcp(request);

        // THEN
        assertThat(mcp).isEqualTo(expected);
    }
}
