// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api;

import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.templates.api.dto.CreatePartialRequest;
import com.libreoutbox.templates.api.dto.PartialResponse;
import com.libreoutbox.templates.api.dto.PartialRevisionResponse;
import com.libreoutbox.templates.api.dto.PartialRevisionSummaryResponse;
import com.libreoutbox.templates.api.dto.UpdatePartialRequest;
import com.libreoutbox.templates.service.PartialService;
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
import org.springframework.data.domain.Sort;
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

/**
 * Partials and layouts of the selected workspace, used by templates by key ({@code {{> footer}}},
 * {@code {{#> layout}}...{{/layout}}}). Changes reach published templates when those are published
 * again, because published revisions pin the partial revisions they were published with.
 */
@Tag(name = "Template partials")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/partials")
@RequiredArgsConstructor
public class PartialController {
    /** Backed by uq_template_partials_key. */
    static final SortPolicy SORT = SortPolicy.of(Sort.by(Sort.Direction.ASC, "key"), "key");

    /** Backed by ix_template_partial_revisions_partial. */
    static final SortPolicy REVISION_SORT =
            SortPolicy.of(Sort.by(Sort.Direction.DESC, "revisionNumber"), "revisionNumber");

    private final PartialService partials;

    @Operation(summary = "List partials by key", description = "Sortable by key.")
    @ApiResponse(responseCode = "200", description = "A page of partials")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:read')")
    @GetMapping
    public PageResponse<PartialResponse> list(@ParameterObject Pageable pageable) {
        return partials.list(CurrentPrincipal.workspaceId(), SORT.apply(pageable));
    }

    @Operation(
            summary = "Create a partial",
            description =
                    "Validated by the renderer as a partial and as a layout ({{> @partial-block}}"
                            + " is allowed). Errors are field errors on content with line, column"
                            + " and, for problems in partials it uses, the partial's key.")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid fields or partial content",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The key is already used",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "503",
            description = "The template renderer is temporarily unavailable",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:write')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PartialResponse create(@Valid @RequestBody CreatePartialRequest request) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return partials.create(principal.workspaceId(), request, principal.userId());
    }

    @Operation(summary = "Get a partial with what uses it")
    @ApiResponse(responseCode = "200", description = "The partial")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:read')")
    @GetMapping("/{id}")
    public PartialResponse get(@PathVariable UUID id) {
        return partials.get(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Update a partial",
            description =
                    "Omitted fields are unchanged; changed content becomes the next revision."
                            + " Published templates keep their pinned revision until they are"
                            + " published again.")
    @ApiResponse(responseCode = "200", description = "The updated partial")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid fields or partial content",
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
            description = "The partial changed concurrently",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "503",
            description = "The template renderer is temporarily unavailable",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:write')")
    @PatchMapping("/{id}")
    public PartialResponse update(
            @PathVariable UUID id, @Valid @RequestBody UpdatePartialRequest request) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return partials.update(principal.workspaceId(), id, request, principal.userId());
    }

    @Operation(
            summary = "Delete a partial",
            description =
                    "Refused with 409 PARTIAL_IN_USE while a template draft or another partial"
                            + " uses it. Published template revisions keep rendering with the"
                            + " revisions they pinned.")
    @ApiResponse(responseCode = "204", description = "Deleted")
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
            description = "The partial is in use (field error PARTIAL_IN_USE names users)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:write')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        partials.delete(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(summary = "List revisions of a partial, newest first")
    @ApiResponse(responseCode = "200", description = "A page of revisions without content")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:read')")
    @GetMapping("/{id}/revisions")
    public PageResponse<PartialRevisionSummaryResponse> revisions(
            @PathVariable UUID id, @ParameterObject Pageable pageable) {
        return partials.revisions(
                CurrentPrincipal.workspaceId(), id, REVISION_SORT.apply(pageable));
    }

    @Operation(summary = "Get a revision of a partial with its content")
    @ApiResponse(responseCode = "200", description = "The revision")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:read')")
    @GetMapping("/{id}/revisions/{revisionId}")
    public PartialRevisionResponse revision(@PathVariable UUID id, @PathVariable UUID revisionId) {
        return partials.revision(CurrentPrincipal.workspaceId(), id, revisionId);
    }
}
