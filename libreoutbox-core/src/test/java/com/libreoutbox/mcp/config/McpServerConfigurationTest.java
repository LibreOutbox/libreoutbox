// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.modelcontextprotocol.spec.McpSchema;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerProperties;

class McpServerConfigurationTest {

    @Test
    void given_listingSettings_when_serverInfoIsBuilt_then_titleWebsiteAndIconAreAnnounced() {
        // GIVEN
        McpServerProperties server = new McpServerProperties();
        server.setName("libreoutbox");
        server.setVersion("1.0.0");

        // WHEN
        McpSchema.Implementation info =
                McpServerConfiguration.serverInfo(
                        server, properties("https://example.com", "https://example.com/icon.png"));

        // THEN
        assertThat(info.name()).isEqualTo("libreoutbox");
        assertThat(info.version()).isEqualTo("1.0.0");
        assertThat(info.title()).isEqualTo("Example Mail");
        assertThat(info.description()).isNotBlank();
        assertThat(info.websiteUrl()).isEqualTo("https://example.com");
        assertThat(info.icons())
                .extracting(McpSchema.Icon::src)
                .containsExactly("https://example.com/icon.png");
    }

    @Test
    void given_noListingUrls_when_serverInfoIsBuilt_then_onlyTitleIsAdded() {
        // GIVEN
        McpServerProperties server = new McpServerProperties();

        // WHEN
        McpSchema.Implementation info =
                McpServerConfiguration.serverInfo(server, properties(null, ""));

        // THEN
        assertThat(info.title()).isEqualTo("Example Mail");
        assertThat(info.websiteUrl()).isNull();
        assertThat(info.icons()).isNullOrEmpty();
    }

    private static McpProperties properties(String websiteUrl, String iconUrl) {
        return new McpProperties(
                true,
                null,
                List.of(),
                300,
                Duration.ofMinutes(15),
                "Example Mail",
                websiteUrl,
                iconUrl,
                null,
                null,
                null,
                null);
    }
}
