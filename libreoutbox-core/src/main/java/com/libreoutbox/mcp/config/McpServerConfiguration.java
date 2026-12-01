// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.config;

import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.PrincipalAuthentication;
import com.libreoutbox.mcp.engine.McpGuides;
import com.libreoutbox.mcp.engine.McpToolCatalog;
import com.libreoutbox.mcp.engine.McpToolExecutor;
import com.libreoutbox.mcp.engine.McpToolSet;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.transport.DefaultServerTransportSecurityValidator;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.List;
import java.util.Map;
import org.springframework.ai.mcp.customizer.McpServerCustomizer;
import org.springframework.ai.mcp.server.common.autoconfigure.properties.McpServerProperties;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStatelessServerTransport;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Wires LibreOutbox's tools and guides into Spring AI's stateless MCP server (streamable HTTP
 * without sessions, so any API node can answer any request). The transport is customized to refuse
 * unexpected browser origins and to capture the authenticated principal of the HTTP request for the
 * tool executor; tools never receive credentials from the client, and the workspace a tool names is
 * checked against the caller's grant and membership on every call.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnNodeRole(NodeRole.API)
@ConditionalOnBooleanProperty(name = "libreoutbox.mcp.enabled", matchIfMissing = true)
public class McpServerConfiguration {
    private static final String DESCRIPTION =
            "Send transactional and marketing email, manage contacts, audiences, templates,"
                    + " campaigns and sequences in the LibreOutbox workspaces you connect.";

    @Bean
    McpToolCatalog libreOutboxMcpToolCatalog(List<McpToolSet> tools, McpToolExecutor executor) {
        return new McpToolCatalog(List.copyOf(tools), executor);
    }

    @Bean
    List<SyncToolSpecification> libreOutboxMcpTools(McpToolCatalog catalog) {
        return catalog.specifications();
    }

    @Bean
    List<SyncResourceSpecification> libreOutboxMcpGuides() {
        return McpGuides.specifications();
    }

    @Bean
    McpServerCustomizer<WebMvcStatelessServerTransport.Builder> libreOutboxMcpTransport(
            McpProperties properties) {
        return builder ->
                builder.securityValidator(
                                DefaultServerTransportSecurityValidator.builder()
                                        .allowedOrigins(properties.allowedOrigins())
                                        .build())
                        .contextExtractor(request -> capturedPrincipal());
    }

    /**
     * The server information of the MCP handshake: Spring AI's name and version, plus the title,
     * website and icon of the installation, which connector directories and clients display.
     */
    @Bean
    McpServerCustomizer<McpServer.StatelessSyncSpecification> libreOutboxMcpServerInfo(
            McpServerProperties server, McpProperties properties) {
        return specification -> specification.serverInfo(serverInfo(server, properties));
    }

    static McpSchema.Implementation serverInfo(
            McpServerProperties server, McpProperties properties) {
        McpSchema.Implementation.Builder info =
                McpSchema.Implementation.builder(server.getName(), server.getVersion())
                        .title(properties.title())
                        .description(DESCRIPTION);

        if (McpProperties.isSet(properties.websiteUrl())) {
            info.websiteUrl(properties.websiteUrl());
        }

        if (McpProperties.isSet(properties.iconUrl())) {
            info.icons(List.of(McpSchema.Icon.builder(properties.iconUrl()).build()));
        }

        return info.build();
    }

    /** The principal authenticated by the security filters for this request, if any. */
    static McpTransportContext capturedPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication instanceof PrincipalAuthentication principal) {
            return McpTransportContext.create(Map.of(McpToolExecutor.AUTHENTICATION, principal));
        }

        return McpTransportContext.EMPTY;
    }
}
