// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.api;

import com.libreoutbox.audiences.api.dto.AudienceContactResponse;
import com.libreoutbox.audiences.api.dto.AudienceEstimateResponse;
import com.libreoutbox.audiences.api.dto.AudienceResponse;
import com.libreoutbox.audiences.api.dto.CreateAudienceRequest;
import com.libreoutbox.audiences.api.dto.EstimateAudienceRequest;
import com.libreoutbox.audiences.api.dto.UpdateAudienceRequest;
import com.libreoutbox.audiences.mapper.AudienceMapper;
import com.libreoutbox.audiences.service.AudienceEvaluationService;
import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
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

/** Audiences (saved contact segments) of the selected workspace. */
@Tag(name = "Audiences")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/audiences")
@RequiredArgsConstructor
public class AudienceController {
    /** Backed by ix_audiences_workspace_created and uq_audiences_key. */
    static final SortPolicy SORT = SortPolicy.newestFirst("key");

    private final AudienceService audiences;
    private final AudienceEvaluationService evaluation;

    @Operation(
            summary = "List audiences, newest first",
            description =
                    "q matches the exact audience id or the start of its key. Sortable by"
                            + " createdAt (default, descending) and key.")
    @ApiResponse(responseCode = "200", description = "A page of audiences")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid filter or sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('audiences:read')")
    @GetMapping
    public PageResponse<AudienceResponse> list(
            @Parameter(description = "Include archived audiences")
                    @RequestParam(defaultValue = "false")
                    boolean includeArchived,
            @Parameter(description = "Audience id or start of the key")
                    @RequestParam(required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String q,
            @ParameterObject Pageable pageable) {
        return audiences.list(
                CurrentPrincipal.workspaceId(), q, includeArchived, SORT.apply(pageable));
    }

    @Operation(summary = "Create an audience")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid audience or definition",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The key is already used",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('audiences:write')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AudienceResponse create(@Valid @RequestBody CreateAudienceRequest request) {
        return audiences.create(CurrentPrincipal.workspaceId(), request);
    }

    @Operation(
            summary = "Estimate the reach of a definition",
            description =
                    "Evaluates the definition over every contact of the workspace; the cost grows"
                            + " with the number of contacts.")
    @ApiResponse(responseCode = "200", description = "The estimate")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid definition",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('audiences:read')")
    @PostMapping("/estimate")
    public AudienceEstimateResponse estimate(@Valid @RequestBody EstimateAudienceRequest request) {
        return AudienceMapper.toResponse(
                evaluation.estimate(CurrentPrincipal.workspaceId(), request.definition()));
    }

    @Operation(summary = "Get an audience")
    @ApiResponse(responseCode = "200", description = "The audience")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('audiences:read')")
    @GetMapping("/{id}")
    public AudienceResponse get(@PathVariable UUID id) {
        return audiences.get(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(summary = "Update an audience")
    @ApiResponse(responseCode = "200", description = "The updated audience")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid update or definition",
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
    @PreAuthorize("@authz.can('audiences:write')")
    @PatchMapping("/{id}")
    public AudienceResponse update(
            @PathVariable UUID id, @Valid @RequestBody UpdateAudienceRequest request) {
        return audiences.update(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(
            summary = "Delete an audience",
            description = "Campaigns keep the definition they copied when they were launched.")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('audiences:write')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        audiences.delete(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "List the eligible contacts of an audience",
            description =
                    "Contacts that match the definition, are subscribed and active, and whose"
                            + " address is not suppressed, in id order. Cursor-paged: evaluation"
                            + " scans a bounded number of contacts after the cursor, so no total"
                            + " is returned and a page may hold fewer contacts than requested (even"
                            + " none) while a next cursor is still returned. Follow the cursor"
                            + " until there is none.")
    @ApiResponse(responseCode = "200", description = "A page of eligible contacts")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid cursor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('audiences:read') and @authz.can('contacts:read')")
    @GetMapping("/{id}/contacts")
    public PageResponse<AudienceContactResponse> contacts(
            @PathVariable UUID id, @Valid @ParameterObject CursorRequest paging) {
        return audiences.contacts(CurrentPrincipal.workspaceId(), id, paging);
    }
}
