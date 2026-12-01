// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.apikeys.api;

import com.libreoutbox.apikeys.api.dto.ApiKeyResponse;
import com.libreoutbox.apikeys.api.dto.CreateApiKeyRequest;
import com.libreoutbox.apikeys.api.dto.CreatedApiKeyResponse;
import com.libreoutbox.apikeys.service.ApiKeyService;
import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** API keys of the selected workspace. Only people can manage keys. */
@Tag(name = "API keys")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/api-keys")
@RequiredArgsConstructor
public class ApiKeyController {
    /** Backed by ix_api_keys_workspace_created. */
    static final SortPolicy SORT = SortPolicy.newestFirst();

    private final ApiKeyService keys;

    @Operation(summary = "List API keys, newest first", description = "Sortable by createdAt.")
    @ApiResponse(responseCode = "200", description = "A page of API keys (never their secrets)")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('api-keys:manage')")
    @GetMapping
    public PageResponse<ApiKeyResponse> list(@ParameterObject Pageable pageable) {
        return keys.list(CurrentPrincipal.workspaceId(), SORT.apply(pageable));
    }

    @Operation(summary = "Create an API key; the secret is returned once")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid scopes",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('api-keys:manage')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedApiKeyResponse create(@Valid @RequestBody CreateApiKeyRequest request) {
        return keys.create(CurrentPrincipal.get(), request);
    }

    @Operation(summary = "Revoke an API key")
    @ApiResponse(responseCode = "204", description = "Revoked")
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('api-keys:manage')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID id) {
        keys.revoke(CurrentPrincipal.workspaceId(), id);
    }
}
