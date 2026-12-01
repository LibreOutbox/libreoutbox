// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.oauth.service.ClientMetadataDocumentFetcher;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import com.libreoutbox.support.OAuthClientFlow;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Clients identified by a client ID metadata document URL, the only kind of OAuth client. */
class ClientMetadataDocumentIntegrationTest extends IntegrationTest {
    /** A new document per test: fetches of one document are limited per node across tests. */
    private final String clientId = "https://claude.ai/oauth/" + UUID.randomUUID();

    @MockitoBean private ClientMetadataDocumentFetcher fetcher;

    @Test
    void given_metadataDocument_when_userConsents_then_tokensAreIssuedForTheUrlClient()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        when(fetcher.fetch(anyString()))
                .thenReturn(
                        Optional.of(
                                Map.of(
                                        "client_id",
                                        clientId,
                                        "client_name",
                                        "Claude Code",
                                        "logo_uri",
                                        "https://claude.ai/logo.png",
                                        "redirect_uris",
                                        List.of(OAuthClientFlow.REDIRECT_URI),
                                        "token_endpoint_auth_method",
                                        "none")));
        String handle = oauth.handle(oauth.authorize(clientId, "contacts:read"));

        // WHEN
        var details =
                mvc.perform(
                        owner.inWorkspace(null)
                                .get("/api/v1/oauth/authorization-requests/{handle}", handle));
        String code = oauth.approve(owner, handle, owner.workspaceId(), List.of("contacts:read"));
        var tokens = oauth.exchange(clientId, code, OAuthClientFlow.VERIFIER);

        // THEN
        details.andExpect(status().isOk())
                .andExpect(jsonPath("$.client.name").value("Claude Code"))
                .andExpect(jsonPath("$.client.clientId").value(clientId))
                .andExpect(jsonPath("$.client.logoUri").value("https://claude.ai/logo.png"));
        tokens.andExpect(status().isOk());
        oauth.mcp((String) Bodies.read(tokens).get("access_token"), "tools/list", Map.of())
                .andExpect(status().isOk());
    }

    @Test
    void given_documentWithOtherRedirectUri_when_userOpensConsent_then_refused() throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        when(fetcher.fetch(anyString()))
                .thenReturn(
                        Optional.of(
                                Map.of(
                                        "client_id",
                                        clientId,
                                        "client_name",
                                        "Impostor",
                                        "redirect_uris",
                                        List.of("https://elsewhere.example.com/cb"))));
        String handle = oauth.handle(oauth.authorize(clientId, "contacts:read"));

        // WHEN
        var details =
                mvc.perform(
                        owner.inWorkspace(null)
                                .get("/api/v1/oauth/authorization-requests/{handle}", handle));

        // THEN
        details.andExpect(status().isPreconditionFailed());
    }

    @Test
    void given_clientIdThatIsNoDocumentUrl_when_authorizing_then_invalidClient() throws Exception {
        // GIVEN
        api.setup("owner@example.com");

        // WHEN
        var result = oauth.authorize("loc_dynamicallyRegistered", "contacts:read");

        // THEN
        result.andExpect(status().isFound())
                .andExpect(
                        header().string(
                                        "Location",
                                        "http://localhost:3000/oauth/consent?error=invalid_client"));
    }

    @Test
    void given_unreachableDocument_when_userOpensConsent_then_refusedWithoutFetchingAgain()
            throws Exception {
        // GIVEN
        var owner = api.setup("owner@example.com");
        when(fetcher.fetch(anyString())).thenReturn(Optional.empty());
        String handle = oauth.handle(oauth.authorize(clientId, "contacts:read"));

        // WHEN
        var first =
                mvc.perform(
                        owner.inWorkspace(null)
                                .get("/api/v1/oauth/authorization-requests/{handle}", handle));
        var second =
                mvc.perform(
                        owner.inWorkspace(null)
                                .get("/api/v1/oauth/authorization-requests/{handle}", handle));

        // THEN
        first.andExpect(status().isPreconditionFailed());
        second.andExpect(status().isTooManyRequests());
        verify(fetcher, times(1)).fetch(clientId);
    }
}
