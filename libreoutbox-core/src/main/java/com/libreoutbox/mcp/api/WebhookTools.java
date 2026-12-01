// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.mcp.api.dto.DeletedResponse;
import com.libreoutbox.mcp.engine.McpToolParams;
import com.libreoutbox.mcp.engine.McpToolSet;
import com.libreoutbox.webhooks.api.dto.CreateWebhookEndpointRequest;
import com.libreoutbox.webhooks.api.dto.UpdateWebhookEndpointRequest;
import com.libreoutbox.webhooks.api.dto.WebhookEndpointResponse;
import com.libreoutbox.webhooks.service.WebhookEndpointService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * MCP tools for webhook endpoints: the outbound HTTP targets that sequence WEBHOOK steps call by
 * key. Signing secrets are write-only; results only say whether one is configured.
 */
@Component
@Validated
@RequiredArgsConstructor
public class WebhookTools implements McpToolSet {
    private final WebhookEndpointService endpoints;

    @McpTool(
            name = "list_webhook_endpoints",
            title = "List webhook endpoints",
            description =
                    "List webhook endpoints (key, name, URL, whether requests are signed), newest"
                            + " first, optionally by a key prefix. Sequence WEBHOOK steps refer to"
                            + " them by key.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('webhooks:read')")
    public PageResponse<WebhookEndpointResponse> listWebhookEndpoints(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "A key prefix or an exact endpoint id", required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String search,
            @McpToolParam(description = McpToolParams.PAGE, required = false) @Min(0) Integer page,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        return endpoints.list(workspaceId, search, Pagination.newestFirst(page, size));
    }

    @McpTool(
            name = "get_webhook_endpoint",
            title = "Get webhook endpoint",
            description = "Get a webhook endpoint without its signing secret.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('webhooks:read')")
    public WebhookEndpointResponse getWebhookEndpoint(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Webhook endpoint id") @NotNull UUID endpointId) {
        return endpoints.get(workspaceId, endpointId);
    }

    @McpTool(
            name = "create_webhook_endpoint",
            title = "Create webhook endpoint",
            description =
                    "Create a webhook endpoint for sequence WEBHOOK steps: key, name, a public URL"
                            + " (private and internal addresses are refused) and an optional HMAC"
                            + " signing secret of 32-256 characters, which is write-only.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('webhooks:manage')")
    public WebhookEndpointResponse createWebhookEndpoint(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "key, name, url and optional signingSecret") @Valid @NotNull
                    CreateWebhookEndpointRequest endpoint) {
        return endpoints.create(workspaceId, endpoint);
    }

    @McpTool(
            name = "update_webhook_endpoint",
            title = "Update webhook endpoint",
            description =
                    "Change a webhook endpoint's key, name, URL or signing secret (an empty secret"
                            + " removes it). Running sequences call the new URL from their next"
                            + " WEBHOOK step; confirm URL changes with the user.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('webhooks:manage')")
    public WebhookEndpointResponse updateWebhookEndpoint(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Webhook endpoint id") @NotNull UUID endpointId,
            @McpToolParam(description = "Fields to change") @Valid @NotNull
                    UpdateWebhookEndpointRequest changes) {
        return endpoints.update(workspaceId, endpointId, changes);
    }

    @McpTool(
            name = "delete_webhook_endpoint",
            title = "Delete webhook endpoint",
            description =
                    "Delete a webhook endpoint; sequence steps that use its key fail afterwards."
                            + " Confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('webhooks:manage')")
    public DeletedResponse deleteWebhookEndpoint(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Webhook endpoint id") @NotNull UUID endpointId) {
        endpoints.delete(workspaceId, endpointId);

        return DeletedResponse.of(endpointId);
    }
}
