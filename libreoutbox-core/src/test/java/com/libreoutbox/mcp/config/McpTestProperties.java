// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.config;

import java.util.Map;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** MCP settings for unit tests, bound like Spring Boot does. */
public final class McpTestProperties {
    private McpTestProperties() {}

    /** The defaults: the MCP URL follows {@code libreoutbox.public-url}. */
    public static McpProperties defaults() {
        return bind(Map.of());
    }

    /** The defaults with {@code libreoutbox.mcp.url} set. */
    public static McpProperties withUrl(String url) {
        return bind(Map.of("libreoutbox.mcp.url", url));
    }

    private static McpProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bindOrCreate("libreoutbox.mcp", Bindable.of(McpProperties.class));
    }
}
