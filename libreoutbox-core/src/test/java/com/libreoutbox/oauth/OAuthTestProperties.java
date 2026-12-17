// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.mcp.config.McpResource;
import com.libreoutbox.mcp.config.McpTestProperties;
import com.libreoutbox.oauth.config.OAuthEndpoints;
import com.libreoutbox.oauth.config.OAuthProperties;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** Default OAuth settings for unit tests, bound like Spring Boot does. */
public final class OAuthTestProperties {
    private OAuthTestProperties() {}

    public static OAuthProperties defaults() {
        return new OAuthProperties(
                true,
                null,
                "https://app.example.com/oauth/consent",
                Duration.ofMinutes(15),
                Duration.ofDays(30),
                Duration.ofMinutes(1),
                Duration.ofMinutes(15),
                new OAuthProperties.ClientMetadataDocuments(
                        List.of(),
                        Duration.ofSeconds(3),
                        16384,
                        Duration.ofDays(1),
                        Duration.ofMinutes(1),
                        3,
                        2),
                new OAuthProperties.RateLimits(60, 30),
                Duration.ofDays(7));
    }

    public static LibreOutboxProperties libreOutbox() {
        return new Binder(
                        new MapConfigurationPropertySource(
                                Map.of("libreoutbox.public-url", "https://api.example.com")))
                .bind("libreoutbox", Bindable.of(LibreOutboxProperties.class))
                .get();
    }

    public static OAuthEndpoints endpoints() {
        return new OAuthEndpoints(
                defaults(), new McpResource(libreOutbox(), McpTestProperties.defaults()));
    }
}
