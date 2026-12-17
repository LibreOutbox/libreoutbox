// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.mcp.config.McpProperties;
import com.libreoutbox.mcp.config.McpResource;
import com.libreoutbox.mcp.config.McpTestProperties;
import com.libreoutbox.spi.oauth.AccessTokenResolver;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

class ProtectedResourceMetadataControllerTest {
    private final AccessTokenResolver tokens = mock(AccessTokenResolver.class);

    @Test
    void given_listingUrls_when_metadataIsRead_then_policyTermsAndDocumentationAreNamed() {
        // GIVEN
        when(tokens.authorizationServers()).thenReturn(List.of("https://api.example.com"));
        var controller = controller(listing("https://example.com/privacy", null));

        // WHEN
        var metadata = controller.metadata().getBody();

        // THEN
        assertThat(metadata.resource()).isEqualTo("https://api.example.com/mcp");
        assertThat(metadata.resourceName()).isEqualTo("Example Mail");
        assertThat(metadata.resourcePolicyUri()).isEqualTo("https://example.com/privacy");
        assertThat(metadata.resourceTosUri()).isEqualTo("https://example.com/terms");
        assertThat(metadata.resourceDocumentation()).isNull();
    }

    @Test
    void given_challengeToken_when_requested_then_servedAsPlainText() {
        // GIVEN
        var controller = controller(listing(null, " token-123 "));

        // WHEN
        var response = controller.openaiAppsChallenge();

        // THEN
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.TEXT_PLAIN))
                .isTrue();
        assertThat(response.getBody()).isEqualTo("token-123");
    }

    @Test
    void given_noChallengeToken_when_requested_then_notFound() {
        // GIVEN
        var controller = controller(listing(null, ""));

        // WHEN
        var response = controller.openaiAppsChallenge();

        // THEN
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private ProtectedResourceMetadataController controller(McpProperties properties) {
        return new ProtectedResourceMetadataController(
                new McpResource(libreOutbox(), McpTestProperties.defaults()), properties, tokens);
    }

    private static McpProperties listing(String privacyPolicyUrl, String challenge) {
        return new McpProperties(
                true,
                null,
                List.of(),
                300,
                Duration.ofMinutes(15),
                "Example Mail",
                "https://example.com",
                null,
                "",
                privacyPolicyUrl,
                "https://example.com/terms",
                challenge);
    }

    private static LibreOutboxProperties libreOutbox() {
        return new Binder(
                        new MapConfigurationPropertySource(
                                Map.of("libreoutbox.public-url", "https://api.example.com")))
                .bind("libreoutbox", Bindable.of(LibreOutboxProperties.class))
                .get();
    }
}
