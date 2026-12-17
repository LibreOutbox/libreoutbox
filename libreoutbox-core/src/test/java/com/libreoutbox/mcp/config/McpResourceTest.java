// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.config.LibreOutboxProperties;
import java.util.Map;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class McpResourceTest {

    @ParameterizedTest
    @CsvSource({
        "https://api.example.com, https://api.example.com/mcp,"
                + " https://api.example.com/.well-known/oauth-protected-resource/mcp",
        "https://api.example.com//, https://api.example.com/mcp,"
                + " https://api.example.com/.well-known/oauth-protected-resource/mcp"
    })
    void given_noMcpUrl_when_created_then_resourceFollowsPublicUrl(
            String publicUrl, String uri, String metadataUrl) {
        // GIVEN
        var properties = libreOutbox(publicUrl);

        // WHEN
        var resource = new McpResource(properties, McpTestProperties.defaults());

        // THEN
        assertThat(resource.uri()).isEqualTo(uri);
        assertThat(resource.metadataUrl()).isEqualTo(metadataUrl);
    }

    @ParameterizedTest
    @CsvSource({
        "https://mcp.example.com, https://mcp.example.com,"
                + " https://mcp.example.com/.well-known/oauth-protected-resource",
        "https://mcp.example.com/, https://mcp.example.com,"
                + " https://mcp.example.com/.well-known/oauth-protected-resource",
        "https://mcp.example.com:8443, https://mcp.example.com:8443,"
                + " https://mcp.example.com:8443/.well-known/oauth-protected-resource",
        "https://example.com/tools/mcp/, https://example.com/tools/mcp,"
                + " https://example.com/.well-known/oauth-protected-resource/tools/mcp"
    })
    void given_mcpUrl_when_created_then_resourceIsMcpUrlWithPathInsertedMetadata(
            String url, String uri, String metadataUrl) {
        // GIVEN
        var properties = libreOutbox("https://api.example.com");

        // WHEN
        var resource = new McpResource(properties, McpTestProperties.withUrl(url));

        // THEN
        assertThat(resource.uri()).isEqualTo(uri);
        assertThat(resource.metadataUrl()).isEqualTo(metadataUrl);
        assertThat(resource.unauthorizedChallenge(false))
                .isEqualTo("Bearer resource_metadata=\"" + metadataUrl + "\"");
    }

    private static LibreOutboxProperties libreOutbox(String publicUrl) {
        return new Binder(
                        new MapConfigurationPropertySource(
                                Map.of("libreoutbox.public-url", publicUrl)))
                .bind("libreoutbox", Bindable.of(LibreOutboxProperties.class))
                .get();
    }
}
