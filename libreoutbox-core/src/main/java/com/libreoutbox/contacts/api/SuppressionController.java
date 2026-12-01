// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.api;

import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.contacts.api.dto.CreateSuppressionRequest;
import com.libreoutbox.contacts.api.dto.SuppressionResponse;
import com.libreoutbox.contacts.service.SuppressionService;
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
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The suppression list of the selected workspace. */
@Tag(name = "Suppressions")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/suppressions")
@RequiredArgsConstructor
public class SuppressionController {
    /** Backed by ix_suppressions_workspace_suppressed. */
    static final SortPolicy SORT =
            SortPolicy.of(Sort.by(Sort.Direction.DESC, "suppressedAt"), "suppressedAt");

    private final SuppressionService suppressions;

    @Operation(
            summary = "List suppressed addresses, most recently suppressed first",
            description =
                    "q matches the start of the email address (case-insensitive). Sortable by"
                            + " suppressedAt. Pages are not counted (totalElements is null).")
    @ApiResponse(responseCode = "200", description = "A page of suppressions")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid filter",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('contacts:read')")
    @GetMapping
    public PageResponse<SuppressionResponse> list(
            @Parameter(description = "Start of the email address")
                    @RequestParam(required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String q,
            @ParameterObject Pageable pageable) {
        return suppressions.list(CurrentPrincipal.workspaceId(), q, SORT.apply(pageable));
    }

    @Operation(
            summary = "Suppress an address",
            description =
                    "Upsert: an address that is already suppressed keeps its more severe reason."
                            + " Bounce and complaint reasons also update the matching contact's"
                            + " status.")
    @ApiResponse(responseCode = "201", description = "Suppressed")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid address or reason",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('contacts:write')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SuppressionResponse create(@Valid @RequestBody CreateSuppressionRequest request) {
        return suppressions.create(CurrentPrincipal.workspaceId(), request);
    }

    @Operation(
            summary = "Remove a suppression",
            description = "The address may receive email again and its contact is reactivated.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('contacts:write')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        suppressions.delete(CurrentPrincipal.workspaceId(), id);
    }
}
