// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.webhooks.api;

import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.webhooks.api.dto.CreateWebhookEndpointRequest;
import com.libreoutbox.webhooks.api.dto.UpdateWebhookEndpointRequest;
import com.libreoutbox.webhooks.api.dto.WebhookEndpointResponse;
import com.libreoutbox.webhooks.service.WebhookEndpointService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Webhook endpoints of the selected workspace, called by sequence WEBHOOK steps. */
@Tag(name = "Webhook endpoints")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/webhook-endpoints")
@RequiredArgsConstructor
public class WebhookEndpointController {
    /** Backed by ix_webhook_endpoints_workspace_created and uq_webhook_endpoints_key. */
    static final SortPolicy SORT = SortPolicy.newestFirst("key");

    private final WebhookEndpointService endpoints;

    @Operation(
            summary = "List webhook endpoints, newest first",
            description =
                    "q matches the exact endpoint id or the start of its key. Sortable by"
                            + " createdAt (default, descending) and key.")
    @ApiResponse(responseCode = "200", description = "A page of endpoints")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid filter or sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('webhooks:read')")
    @GetMapping
    public PageResponse<WebhookEndpointResponse> list(
            @Parameter(description = "Endpoint id or start of the key")
                    @RequestParam(required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String q,
            @ParameterObject Pageable pageable) {
        return endpoints.list(CurrentPrincipal.workspaceId(), q, SORT.apply(pageable));
    }

    @Operation(summary = "Create a webhook endpoint")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid key, URL or forbidden destination",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The key is already used",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('webhooks:manage')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WebhookEndpointResponse create(
            @Valid @RequestBody CreateWebhookEndpointRequest request) {
        return endpoints.create(CurrentPrincipal.workspaceId(), request);
    }

    @Operation(summary = "Get a webhook endpoint")
    @ApiResponse(responseCode = "200", description = "The endpoint")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('webhooks:read')")
    @GetMapping("/{id}")
    public WebhookEndpointResponse get(@PathVariable UUID id) {
        return endpoints.get(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Update a webhook endpoint",
            description =
                    "Omitted fields are unchanged; an empty signingSecret removes the secret.")
    @ApiResponse(responseCode = "200", description = "The updated endpoint")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid key, URL or forbidden destination",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The key is already used",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('webhooks:manage')")
    @PatchMapping("/{id}")
    public WebhookEndpointResponse update(
            @PathVariable UUID id, @Valid @RequestBody UpdateWebhookEndpointRequest request) {
        return endpoints.update(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(summary = "Delete a webhook endpoint")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('webhooks:manage')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        endpoints.delete(CurrentPrincipal.workspaceId(), id);
    }
}
