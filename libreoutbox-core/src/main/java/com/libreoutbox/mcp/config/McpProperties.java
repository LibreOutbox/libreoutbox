// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.config;

import com.libreoutbox.common.config.LibreOutboxProperties;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The MCP server at {@code /mcp} ({@code libreoutbox.mcp.*}). Protocol settings (stateless
 * streamable HTTP, server name, version, instructions) live in Spring AI's {@code
 * spring.ai.mcp.server.*}, with LibreOutbox's defaults in {@code libreoutbox-defaults.yml}.
 *
 * <p>The listing settings describe an installation that is published in the Claude or ChatGPT
 * connector directories: they appear in the server information of the MCP handshake and in the
 * protected resource metadata (RFC 9728). Every URL must use HTTPS.
 *
 * @param enabled serve the MCP endpoint on {@code api} nodes
 * @param url the public URL of the MCP server, which users paste into their MCP client and access
 *     tokens are bound to (the protected resource, RFC 8707 and RFC 9728). It is also the base of
 *     the embedded authorization server ({@code <url>/oauth/...}) and its default issuer. Empty
 *     means {@code libreoutbox.public-url} followed by {@code /mcp}, so MCP shares the API's host.
 *     Set it to serve MCP from its own host, such as {@code https://mcp.example.com}, whose reverse
 *     proxy prefixes every path with {@code /mcp}: everything MCP clients use lives there
 * @param allowedOrigins browser origins allowed to call the endpoint (for example an MCP
 *     inspector); requests with any other {@code Origin} header are refused, as the MCP transport
 *     specification requires against DNS rebinding. Server-side clients send no Origin
 * @param requestsPerMinute MCP requests per OAuth grant and minute, per node; unauthenticated
 *     requests are limited per client address
 * @param confirmationTtl how long a prepared confirmation (campaign launch) stays valid
 * @param title human-readable server name shown by MCP clients
 * @param websiteUrl home page of the installation (server information {@code websiteUrl})
 * @param iconUrl square icon of the installation (PNG, SVG or WebP) shown by MCP clients
 * @param documentationUrl user documentation of the connector (RFC 9728 {@code
 *     resource_documentation})
 * @param privacyPolicyUrl privacy policy of the installation, required for directory listings (RFC
 *     9728 {@code resource_policy_uri})
 * @param termsOfServiceUrl terms of service of the installation (RFC 9728 {@code resource_tos_uri})
 * @param openaiAppsChallenge the domain verification token the OpenAI platform asks to serve at
 *     {@code /.well-known/openai-apps-challenge}; empty answers 404
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.mcp")
public record McpProperties(
        @DefaultValue("true") boolean enabled,
        @Pattern(regexp = OPTIONAL_HTTP_URL) String url,
        @DefaultValue List<String> allowedOrigins,
        @DefaultValue("300") @Min(1) @Max(100000) int requestsPerMinute,
        @DefaultValue("PT15M") @NotNull Duration confirmationTtl,
        @DefaultValue("LibreOutbox") @NotBlank @Size(max = 100) String title,
        @Pattern(regexp = HTTPS_URL) String websiteUrl,
        @Pattern(regexp = HTTPS_URL) String iconUrl,
        @Pattern(regexp = HTTPS_URL) String documentationUrl,
        @Pattern(regexp = HTTPS_URL) String privacyPolicyUrl,
        @Pattern(regexp = HTTPS_URL) String termsOfServiceUrl,
        @Pattern(regexp = "^[A-Za-z0-9._~-]{0,512}$") String openaiAppsChallenge) {

    /** Empty or an absolute HTTPS URL without whitespace. */
    static final String HTTPS_URL = "^(https://[^\\s]{1,1000})?$";

    /** Empty or an absolute http(s) URL without query or fragment. */
    static final String OPTIONAL_HTTP_URL = "^(" + LibreOutboxProperties.ABSOLUTE_HTTP_URL + ")?$";

    /** Whether an optional setting has a value. */
    public static boolean isSet(String value) {
        return value != null && !value.isBlank();
    }
}
