// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.api;

import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.templates.api.dto.CreateTemplateRequest;
import com.libreoutbox.templates.api.dto.PreviewTemplateRequest;
import com.libreoutbox.templates.api.dto.TemplatePreviewContextResponse;
import com.libreoutbox.templates.api.dto.TemplatePreviewResponse;
import com.libreoutbox.templates.api.dto.TemplateResponse;
import com.libreoutbox.templates.api.dto.TemplateRevisionResponse;
import com.libreoutbox.templates.api.dto.TemplateRevisionSummaryResponse;
import com.libreoutbox.templates.api.dto.TemplateTestResponse;
import com.libreoutbox.templates.api.dto.TemplateVariablesResponse;
import com.libreoutbox.templates.api.dto.TestTemplateRequest;
import com.libreoutbox.templates.api.dto.UpdateTemplatePreviewContextRequest;
import com.libreoutbox.templates.api.dto.UpdateTemplateRequest;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.service.TemplatePreviewContextService;
import com.libreoutbox.templates.service.TemplatePreviewService;
import com.libreoutbox.templates.service.TemplateService;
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
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Email templates of the selected workspace: drafts, published revisions, previews and tests. */
@Tag(name = "Templates")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/templates")
@RequiredArgsConstructor
public class TemplateController {
    /** Backed by ix_templates_workspace and uq_templates_key. */
    static final SortPolicy SORT = SortPolicy.newestFirst("key");

    /** Backed by uq_template_revisions_number. */
    static final SortPolicy REVISION_SORT =
            SortPolicy.of(Sort.by(Sort.Direction.DESC, "revisionNumber"), "revisionNumber");

    private final TemplateService templates;
    private final TemplatePreviewService previews;
    private final TemplatePreviewContextService contexts;

    @Operation(
            summary = "List templates, newest first",
            description =
                    "q matches the exact template id or the start of its key. Sortable by"
                            + " createdAt (default, descending) and key.")
    @ApiResponse(responseCode = "200", description = "A page of templates")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid filter or sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:read')")
    @GetMapping
    public PageResponse<TemplateResponse> list(
            @Parameter(description = "Only templates of this category")
                    @RequestParam(required = false)
                    TemplateCategory category,
            @Parameter(description = "Template id or start of the key")
                    @RequestParam(required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String q,
            @ParameterObject Pageable pageable) {
        return templates.list(CurrentPrincipal.workspaceId(), category, q, SORT.apply(pageable));
    }

    @Operation(summary = "Create a template draft")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description =
                    "Invalid fields or template (field errors carry the renderer's TEMPLATE_* codes"
                            + " with line, column and partial)",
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
    public TemplateResponse create(@Valid @RequestBody CreateTemplateRequest request) {
        return templates.create(CurrentPrincipal.workspaceId(), request);
    }

    @Operation(summary = "Get a template")
    @ApiResponse(responseCode = "200", description = "The template")
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:read')")
    @GetMapping("/{id}")
    public TemplateResponse get(@PathVariable UUID id) {
        return templates.get(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Update a template draft",
            description = "Omitted fields are unchanged; an empty preheader or text clears it.")
    @ApiResponse(responseCode = "200", description = "The updated template")
    @ApiResponse(
            responseCode = "400",
            description =
                    "Invalid fields or template (field errors carry the renderer's TEMPLATE_* codes"
                            + " with line, column and partial)",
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
            description = "The key is already used, or the template changed concurrently",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "503",
            description = "The template renderer is temporarily unavailable",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:write')")
    @PatchMapping("/{id}")
    public TemplateResponse update(
            @PathVariable UUID id, @Valid @RequestBody UpdateTemplateRequest request) {
        return templates.update(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(
            summary = "Delete a template and its revisions",
            description = "Sends that still reference the template fail with a clear error.")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:write')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        templates.delete(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Publish the draft as a new revision",
            description =
                    "Validates the draft again and pins the current revisions of the partials it"
                            + " uses. A no-op when the content and the partial revisions equal the"
                            + " latest revision.")
    @ApiResponse(responseCode = "200", description = "The template with its published revision")
    @ApiResponse(
            responseCode = "400",
            description = "The draft is invalid",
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
            responseCode = "503",
            description = "The template renderer is temporarily unavailable",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:publish')")
    @PostMapping("/{id}/publish")
    public TemplateResponse publish(@PathVariable UUID id) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return templates.publish(principal.workspaceId(), id, principal.userId());
    }

    @Operation(
            summary = "List published revisions, newest first",
            description = "Sortable by revisionNumber (default, descending).")
    @ApiResponse(responseCode = "200", description = "A page of revisions without bodies")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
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
    public PageResponse<TemplateRevisionSummaryResponse> revisions(
            @PathVariable UUID id, @ParameterObject Pageable pageable) {
        return templates.revisions(
                CurrentPrincipal.workspaceId(), id, REVISION_SORT.apply(pageable));
    }

    @Operation(summary = "Get a published revision with its content")
    @ApiResponse(responseCode = "200", description = "The revision")
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:read')")
    @GetMapping("/{id}/revisions/{revisionId}")
    public TemplateRevisionResponse revision(@PathVariable UUID id, @PathVariable UUID revisionId) {
        return templates.revision(CurrentPrincipal.workspaceId(), id, revisionId);
    }

    @Operation(
            summary = "Render the draft with sample data",
            description =
                    "Renders through the renderer service with the current partials. Show the"
                            + " HTML only in a sandboxed iframe without scripts (sandbox=\"\")"
                            + " and debounce live previews (about 300 ms). Rendering for an"
                            + " existing contact (contactId) also requires contacts:read.")
    @ApiResponse(responseCode = "200", description = "The rendered email")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid data or rendering failed",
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
            responseCode = "503",
            description = "The template renderer is temporarily unavailable",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:read')")
    @PostMapping("/{id}/preview")
    public TemplatePreviewResponse preview(
            @PathVariable UUID id, @Valid @RequestBody PreviewTemplateRequest request) {
        return previews.preview(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(
            summary = "Get the template's preview context",
            description =
                    "The contact and sample data the workspace's editors preview this template"
                            + " with. An empty context (no contact, empty data) when none was"
                            + " saved.")
    @ApiResponse(responseCode = "200", description = "The preview context")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found (also for templates of another workspace)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:read')")
    @GetMapping("/{id}/preview-context")
    public TemplatePreviewContextResponse previewContext(@PathVariable UUID id) {
        return contexts.get(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Save the template's preview context",
            description =
                    "Replaces the shared preview context. The contact must belong to the"
                            + " workspace; data is limited to 64 KB as JSON, 8 levels and 200"
                            + " keys.")
    @ApiResponse(responseCode = "200", description = "The saved preview context")
    @ApiResponse(
            responseCode = "400",
            description = "Unknown contact or invalid data",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found (also for templates of another workspace)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "Saved concurrently",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:write')")
    @PutMapping("/{id}/preview-context")
    public TemplatePreviewContextResponse savePreviewContext(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateTemplatePreviewContextRequest request) {
        return contexts.put(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(
            summary = "List the variable paths available for insertion",
            description =
                    "Paths and JSON types (never values) of the model the template is rendered"
                            + " with: contact.* of the given contact (default: the preview"
                            + " context's contact, else the sample contact), data.* of the saved"
                            + " sample data, workspace.name and unsubscribeUrl. At most 500"
                            + " paths.")
    @ApiResponse(responseCode = "200", description = "The variable paths")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "The template or contact was not found in the workspace",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('templates:read')")
    @GetMapping("/{id}/variables")
    public TemplateVariablesResponse variables(
            @PathVariable UUID id,
            @Parameter(description = "Contact whose attributes to list")
                    @RequestParam(required = false)
                    UUID contactId) {
        return contexts.variables(CurrentPrincipal.workspaceId(), id, contactId);
    }

    @Operation(
            summary = "Send the rendered draft to one address",
            description =
                    "Sends synchronously through the workspace's default provider with a [Test]"
                            + " subject prefix. Provider failures are reported with a stable code."
                            + " Rendering for an existing contact (contactId) also requires"
                            + " contacts:read.")
    @ApiResponse(responseCode = "200", description = "The outcome of the send")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request or rendering failed",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "402",
            description = "Usage limit reached",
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
            description = "No usable default provider",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "503",
            description = "The template renderer is temporarily unavailable",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('messages:send')")
    @PostMapping("/{id}/test")
    public TemplateTestResponse test(
            @PathVariable UUID id, @Valid @RequestBody TestTemplateRequest request) {
        return previews.test(CurrentPrincipal.workspaceId(), id, request);
    }
}
