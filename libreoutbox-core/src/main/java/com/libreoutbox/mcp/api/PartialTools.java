// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.mcp.api.dto.DeletedResponse;
import com.libreoutbox.mcp.engine.McpToolParams;
import com.libreoutbox.mcp.engine.McpToolSet;
import com.libreoutbox.templates.api.dto.CreatePartialRequest;
import com.libreoutbox.templates.api.dto.PartialResponse;
import com.libreoutbox.templates.api.dto.PartialRevisionResponse;
import com.libreoutbox.templates.api.dto.PartialRevisionSummaryResponse;
import com.libreoutbox.templates.api.dto.UpdatePartialRequest;
import com.libreoutbox.templates.service.PartialService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * MCP tools for template partials and layouts: reusable Handlebars snippets that templates include
 * with {{> key}}, and layouts (partials containing {{> @partial-block}}) that wrap a template's
 * content with {{#> key}}...{{/key}}. Every save is a revision; publishing a template pins the
 * partial revisions it uses, so templates must be published again to pick up a changed partial.
 */
@Component
@Validated
@RequiredArgsConstructor
public class PartialTools implements McpToolSet {
    private final PartialService partials;

    @McpTool(
            name = "list_partials",
            title = "List partials and layouts",
            description =
                    "List the workspace's partials and layouts by key, with their display name"
                            + " and current revision. Templates include a partial with"
                            + " {{> key}} and wrap their content in a layout with"
                            + " {{#> key}}...{{/key}}.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public PageResponse<PartialResponse> listPartials(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = McpToolParams.PAGE, required = false) @Min(0) Integer page,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        return partials.list(workspaceId, page, size);
    }

    @McpTool(
            name = "get_partial",
            title = "Get partial or layout",
            description =
                    "Get a partial or layout with its content, the variables it reads, the"
                            + " partials it uses and the templates and partials that use it"
                            + " (usedBy).",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public PartialResponse getPartial(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Partial id") @NotNull UUID partialId) {
        return partials.get(workspaceId, partialId);
    }

    @McpTool(
            name = "create_partial",
            title = "Create partial or layout",
            description =
                    "Create a partial (a snippet such as a footer or a button, included with"
                            + " {{> key}}; it may take hash arguments: {{> button url=data.url}})"
                            + " or a layout (a frame whose content contains {{> @partial-block}}"
                            + " where the template's content goes, used with"
                            + " {{#> key}}...{{/key}}). The key cannot change later. Validated by"
                            + " the renderer like templates; the first revision is saved at"
                            + " once.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:write')")
    public PartialResponse createPartial(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "key, name, optional description and content")
                    @Valid
                    @NotNull
                    CreatePartialRequest partial) {
        return partials.create(workspaceId, partial, CurrentPrincipal.get().userId());
    }

    @McpTool(
            name = "update_partial",
            title = "Update partial or layout",
            description =
                    "Change a partial's or layout's name, description or content; a content"
                            + " change saves a new revision. Template drafts and previews use it at"
                            + " once; published templates keep their pinned revision until they"
                            + " are published again (see usedBy of get_partial).",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:write')")
    public PartialResponse updatePartial(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Partial id") @NotNull UUID partialId,
            @McpToolParam(description = "Fields to change") @Valid @NotNull
                    UpdatePartialRequest changes) {
        return partials.update(workspaceId, partialId, changes, CurrentPrincipal.get().userId());
    }

    @McpTool(
            name = "delete_partial",
            title = "Delete partial or layout",
            description =
                    "Delete a partial or layout. Fails with CONFLICT while a template draft or"
                            + " another partial uses it; published revisions keep their pinned"
                            + " copy. Confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:write')")
    public DeletedResponse deletePartial(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Partial id") @NotNull UUID partialId) {
        partials.delete(workspaceId, partialId);

        return DeletedResponse.of(partialId);
    }

    @McpTool(
            name = "list_partial_revisions",
            title = "List partial revisions",
            description =
                    "List the saved revisions of a partial or layout, newest first. Use"
                            + " get_partial_revision for a revision's content.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public PageResponse<PartialRevisionSummaryResponse> listPartialRevisions(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Partial id") @NotNull UUID partialId,
            @McpToolParam(description = McpToolParams.PAGE, required = false) @Min(0) Integer page,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        return partials.revisions(
                workspaceId,
                partialId,
                Pagination.of(page, size, Sort.by(Sort.Direction.DESC, "revisionNumber")));
    }

    @McpTool(
            name = "get_partial_revision",
            title = "Get partial revision",
            description = "Get one saved revision of a partial or layout with its content.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('templates:read')")
    public PartialRevisionResponse getPartialRevision(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Partial id") @NotNull UUID partialId,
            @McpToolParam(description = "Revision id from list_partial_revisions") @NotNull
                    UUID revisionId) {
        return partials.revision(workspaceId, partialId, revisionId);
    }
}
