// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.identity.entity.User;
import com.libreoutbox.identity.entity.UserStatus;
import com.libreoutbox.identity.repository.UserRepository;
import com.libreoutbox.support.IntegrationTest;
import com.libreoutbox.support.OAuthClientFlow;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Disabled users obtain no OAuth tokens and their existing tokens stop working. */
class McpDisabledUserIntegrationTest extends IntegrationTest {
    private static final String OWNER = "owner@example.com";

    @Autowired private UserRepository users;

    @Test
    void given_disabledUser_when_callingMcpWithAccessToken_then_unauthorized() throws Exception {
        // GIVEN
        var owner = api.setup(OWNER);
        Map<String, Object> tokens = oauth.connect(owner, "contacts:read");
        disable(OWNER);

        // WHEN
        var result = oauth.mcp((String) tokens.get("access_token"), "tools/list", Map.of());

        // THEN
        result.andExpect(status().isUnauthorized());
    }

    @Test
    void given_disabledUser_when_refreshing_then_invalidGrant() throws Exception {
        // GIVEN
        var owner = api.setup(OWNER);
        Map<String, Object> tokens = oauth.connect(owner, "contacts:read");
        disable(OWNER);

        // WHEN
        var result =
                oauth.refresh(
                        (String) tokens.get("client_id"), (String) tokens.get("refresh_token"));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));
    }

    @Test
    void given_userDisabledAfterConsent_when_exchangingCode_then_invalidGrant() throws Exception {
        // GIVEN
        var owner = api.setup(OWNER);
        String clientId = oauth.metadataDocumentClient();
        String handle = oauth.handle(oauth.authorize(clientId, "contacts:read"));
        String code = oauth.approve(owner, handle, owner.workspaceId(), List.of("contacts:read"));
        disable(OWNER);

        // WHEN
        var result = oauth.exchange(clientId, code, OAuthClientFlow.VERIFIER);

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("invalid_grant"));
    }

    private void disable(String email) {
        User user = users.findByEmail(email).orElseThrow();
        user.setStatus(UserStatus.DISABLED);
        users.save(user);
    }
}
