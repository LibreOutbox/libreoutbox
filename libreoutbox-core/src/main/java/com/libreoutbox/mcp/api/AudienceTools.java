// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.audiences.api.dto.AudienceContactResponse;
import com.libreoutbox.audiences.api.dto.AudienceEstimateResponse;
import com.libreoutbox.audiences.api.dto.AudienceResponse;
import com.libreoutbox.audiences.api.dto.CreateAudienceRequest;
import com.libreoutbox.audiences.api.dto.UpdateAudienceRequest;
import com.libreoutbox.audiences.mapper.AudienceMapper;
import com.libreoutbox.audiences.service.AudienceEvaluationService;
import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.validation.BoundedJson;
import com.libreoutbox.mcp.api.dto.DeletedResponse;
import com.libreoutbox.mcp.engine.McpToolParams;
import com.libreoutbox.mcp.engine.McpToolSet;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/** MCP tools for audiences (saved contact segments that campaigns send to). */
@Component
@Validated
@RequiredArgsConstructor
public class AudienceTools implements McpToolSet {
    private final AudienceService audiences;
    private final AudienceEvaluationService evaluation;

    @McpTool(
            name = "list_audiences",
            title = "List audiences",
            description =
                    "List audiences, newest first. Archived audiences are hidden unless requested.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('audiences:read')")
    public PageResponse<AudienceResponse> listAudiences(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(
                            description = "Include archived audiences; default false",
                            required = false)
                    Boolean includeArchived,
            @McpToolParam(description = "Zero-based page; default 0", required = false) @Min(0)
                    Integer page,
            @McpToolParam(description = "Page size 1-100; default 20", required = false)
                    @Min(1)
                    @Max(100)
                    Integer size) {
        return audiences.list(
                workspaceId,
                Boolean.TRUE.equals(includeArchived),
                Pagination.newestFirst(page, size));
    }

    @McpTool(
            name = "get_audience",
            title = "Get audience",
            description = "Get an audience with its definition.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('audiences:read')")
    public AudienceResponse getAudience(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Audience id") @NotNull UUID audienceId) {
        return audiences.get(workspaceId, audienceId);
    }

    @McpTool(
            name = "create_audience",
            title = "Create audience",
            description =
                    "Create an audience. The definition is a predicate over contact.* (see the"
                            + " libreoutbox://guides/predicates resource); {} matches every contact."
                            + " Consent and suppressions always apply on top. Estimate it first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('audiences:write')")
    public AudienceResponse createAudience(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Unique key, name, optional description and definition")
                    @Valid
                    @NotNull
                    CreateAudienceRequest audience) {
        return audiences.create(workspaceId, audience);
    }

    @McpTool(
            name = "update_audience",
            title = "Update audience",
            description =
                    "Change an audience's key, name, description or definition, or archive it"
                            + " (archived: true) so new campaigns cannot use it. Campaigns already"
                            + " launched keep the definition they were launched with.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('audiences:write')")
    public AudienceResponse updateAudience(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Audience id") @NotNull UUID audienceId,
            @McpToolParam(description = "Fields to change") @Valid @NotNull
                    UpdateAudienceRequest changes) {
        return audiences.update(workspaceId, audienceId, changes);
    }

    @McpTool(
            name = "delete_audience",
            title = "Delete audience",
            description =
                    "Delete an audience that no campaign uses (CONFLICT otherwise; archive it"
                            + " instead). Confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('audiences:write')")
    public DeletedResponse deleteAudience(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Audience id") @NotNull UUID audienceId) {
        audiences.delete(workspaceId, audienceId);

        return DeletedResponse.of(audienceId);
    }

    @McpTool(
            name = "estimate_audience",
            title = "Estimate audience size",
            description =
                    "Count contacts matching a saved audience (audienceId) or an unsaved definition,"
                            + " how many may receive marketing email, and how many are excluded as"
                            + " unsubscribed or suppressed. Give exactly one. Scans every contact.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('audiences:read')")
    public AudienceEstimateResponse estimateAudience(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "A saved audience", required = false) UUID audienceId,
            @McpToolParam(description = "A predicate over contact.*", required = false) @BoundedJson
                    Map<String, Object> definition) {
        if ((audienceId == null) == (definition == null)) {
            throw ApiException.invalid("Give exactly one of audienceId or definition.");
        }

        Map<String, Object> predicate =
                audienceId == null
                        ? definition
                        : audiences.get(workspaceId, audienceId).definition();

        return AudienceMapper.toResponse(evaluation.estimate(workspaceId, predicate));
    }

    @McpTool(
            name = "list_audience_contacts",
            title = "List audience contacts",
            description =
                    "List the contacts of an audience that may receive marketing email, in id"
                            + " order. Cursor-paged: a page may hold fewer contacts than requested"
                            + " (even none) while page.nextCursor is set; keep following it until"
                            + " it is absent.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('audiences:read') and @authz.can('contacts:read')")
    public PageResponse<AudienceContactResponse> listAudienceContacts(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Audience id") @NotNull UUID audienceId,
            @McpToolParam(description = McpToolParams.CURSOR, required = false) @Size(max = 200)
                    String cursor,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        return audiences.contacts(workspaceId, audienceId, new CursorRequest(cursor, size));
    }
}
