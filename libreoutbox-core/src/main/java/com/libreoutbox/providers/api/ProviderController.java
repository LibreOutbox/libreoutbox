// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.api;

import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.providers.api.dto.CreateProviderRequest;
import com.libreoutbox.providers.api.dto.FeedbackUrlResponse;
import com.libreoutbox.providers.api.dto.ProviderResponse;
import com.libreoutbox.providers.api.dto.ProviderTestRequest;
import com.libreoutbox.providers.api.dto.ProviderTestResponse;
import com.libreoutbox.providers.api.dto.ProviderTypeResponse;
import com.libreoutbox.providers.api.dto.UpdateProviderRequest;
import com.libreoutbox.providers.service.ProviderService;
import com.libreoutbox.providers.service.ProviderTestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Providers of the selected workspace: where its email is sent through. */
@Tag(name = "Providers")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/providers")
@RequiredArgsConstructor
public class ProviderController {
    /** Backed by ix_providers_workspace. */
    static final SortPolicy SORT = SortPolicy.newestFirst();

    private final ProviderService providers;
    private final ProviderTestService tests;

    @Operation(
            summary = "List providers, newest first",
            description = "Sortable by createdAt (default, descending).")
    @ApiResponse(responseCode = "200", description = "A page of providers")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('providers:read')")
    @GetMapping
    public PageResponse<ProviderResponse> list(@ParameterObject Pageable pageable) {
        return providers.list(CurrentPrincipal.workspaceId(), SORT.apply(pageable));
    }

    @Operation(summary = "Create a provider; the first one becomes the default")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid settings, forbidden host or type not allowed",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('providers:manage')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProviderResponse create(@Valid @RequestBody CreateProviderRequest request) {
        return providers.create(CurrentPrincipal.workspaceId(), request);
    }

    @Operation(summary = "Get a provider")
    @ApiResponse(responseCode = "200", description = "The provider")
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('providers:read')")
    @GetMapping("/{id}")
    public ProviderResponse get(@PathVariable UUID id) {
        return providers.get(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Update a provider",
            description =
                    "Omitted fields are unchanged. The SMTP password is write-only: omit it to keep"
                            + " it, send an empty string to clear it.")
    @ApiResponse(responseCode = "200", description = "The updated provider")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid settings",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('providers:manage')")
    @PatchMapping("/{id}")
    public ProviderResponse update(
            @PathVariable UUID id, @Valid @RequestBody UpdateProviderRequest request) {
        return providers.update(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(summary = "Delete a provider; the oldest remaining becomes the default")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('providers:manage')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        providers.delete(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(summary = "Make a provider the workspace default")
    @ApiResponse(responseCode = "200", description = "The new default provider")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('providers:manage')")
    @PostMapping("/{id}/default")
    public ProviderResponse makeDefault(@PathVariable UUID id) {
        return providers.makeDefault(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Send a test email through a provider",
            description =
                    "Sends synchronously and records the outcome. Failures are reported with a"
                            + " stable error code; provider replies are never returned. A"
                            + " suppressed address is not sent to (SUPPRESSED_ADDRESS), and test"
                            + " emails are rate limited per workspace.")
    @ApiResponse(responseCode = "200", description = "The outcome of the test")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid recipient",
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
            responseCode = "412",
            description = "The provider type is not allowed",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "429",
            description = "Too many test emails from the workspace (RATE_LIMITED)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('providers:manage')")
    @PostMapping("/{id}/test")
    public ProviderTestResponse test(
            @PathVariable UUID id, @Valid @RequestBody ProviderTestRequest request) {
        return tests.test(CurrentPrincipal.workspaceId(), id, request.to().trim());
    }

    @Operation(
            summary = "List the provider types the workspace can configure",
            description =
                    "Each type lists its provider settings (secret ones are write-only), so"
                            + " clients can render provider forms without knowing the types in advance.")
    @ApiResponse(responseCode = "200", description = "The provider types")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('providers:read')")
    @GetMapping("/types")
    public List<ProviderTypeResponse> types() {
        return providers.providerTypes(CurrentPrincipal.workspaceId());
    }

    @Operation(
            summary = "Issue a new feedback webhook URL",
            description =
                    "Returns the URL to configure at the provider for delivery, bounce, complaint"
                            + " and engagement webhooks. It contains a secret token and is shown"
                            + " only once; the previous URL stops working.")
    @ApiResponse(responseCode = "200", description = "The new webhook URL")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "412",
            description = "The provider has no feedback webhooks",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('providers:manage')")
    @PostMapping("/{id}/feedback-url")
    public FeedbackUrlResponse rotateFeedbackUrl(@PathVariable UUID id) {
        return providers.rotateFeedbackUrl(CurrentPrincipal.workspaceId(), id);
    }
}
