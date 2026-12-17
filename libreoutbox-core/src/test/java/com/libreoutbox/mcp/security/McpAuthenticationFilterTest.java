// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.error.ErrorResponses;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.mcp.config.McpResource;
import com.libreoutbox.mcp.config.McpTestProperties;
import com.libreoutbox.mcp.model.McpConnection;
import com.libreoutbox.spi.oauth.AccessTokenGrant;
import com.libreoutbox.spi.oauth.AccessTokenResolver;
import jakarta.servlet.FilterChain;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

class McpAuthenticationFilterTest {
    private static final String RESOURCE = "https://api.example.com/mcp";
    private static final String CHALLENGE =
            "Bearer error=\"invalid_token\", error_description=\"The access token is invalid,"
                    + " expired or revoked\", resource_metadata=\"https://api.example.com/"
                    + ".well-known/oauth-protected-resource/mcp\"";

    private final AccessTokenResolver resolver = mock(AccessTokenResolver.class);
    private final FilterChain chain = mock(FilterChain.class);
    private final McpAuthenticationFilter filter =
            new McpAuthenticationFilter(
                    () -> resolver,
                    new McpResource(properties(), McpTestProperties.defaults()),
                    mock(ErrorResponses.class));

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void given_apiKeyPrincipalAlreadyAuthenticated_when_callingMcp_then_discardedAndChallenged()
            throws Exception {
        // GIVEN
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new PrincipalAuthentication(LibreOutboxPrincipal.user(UUID.randomUUID())));
        when(resolver.resolve(anyString(), anyString())).thenReturn(Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();

        // WHEN
        filter.doFilter(mcpRequest("lo_apikey"), response, chain);

        // THEN
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo(CHALLENGE);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(resolver).resolve("lo_apikey", RESOURCE);
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void given_tokenForMcpResource_when_callingMcp_then_oauthClientIsAuthenticated()
            throws Exception {
        // GIVEN
        UUID user = UUID.randomUUID();
        UUID grant = UUID.randomUUID();
        UUID workspace = UUID.randomUUID();
        when(resolver.resolve("jwt", RESOURCE))
                .thenReturn(
                        Optional.of(
                                new AccessTokenGrant(
                                        user,
                                        grant,
                                        Set.of(workspace),
                                        Set.of("contacts:read", "unknown:scope"))));
        MockHttpServletRequest request = mcpRequest("jwt");
        MockHttpServletResponse response = new MockHttpServletResponse();

        // WHEN
        filter.doFilter(request, response, chain);

        // THEN
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(McpAuthenticationFilter.isOAuthClient(authentication)).isTrue();
        assertThat(((LibreOutboxPrincipal) authentication.getPrincipal()).workspaceId()).isNull();
        assertThat(((LibreOutboxPrincipal) authentication.getPrincipal()).permissions()).isEmpty();
        assertThat(McpConnection.of(authentication))
                .contains(
                        new McpConnection(
                                user, grant, Set.of(workspace), Set.of(Permission.CONTACTS_READ)));
        verify(chain).doFilter(request, response);
    }

    @Test
    void given_otherPath_when_filtering_then_apiKeyPrincipalIsKept() throws Exception {
        // GIVEN
        var authentication =
                new PrincipalAuthentication(LibreOutboxPrincipal.user(UUID.randomUUID()));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/contacts");
        MockHttpServletResponse response = new MockHttpServletResponse();

        // WHEN
        filter.doFilter(request, response, chain);

        // THEN
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(authentication);
        assertThat(McpAuthenticationFilter.isOAuthClient(authentication)).isFalse();
    }

    private static MockHttpServletRequest mcpRequest(String bearer) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/mcp");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);

        return request;
    }

    private static LibreOutboxProperties properties() {
        return new Binder(
                        new MapConfigurationPropertySource(
                                Map.of("libreoutbox.public-url", "https://api.example.com")))
                .bind("libreoutbox", Bindable.of(LibreOutboxProperties.class))
                .get();
    }
}
