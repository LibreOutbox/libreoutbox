// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.mcp.api.dto.DeletedResponse;
import com.libreoutbox.mcp.engine.McpToolParams;
import com.libreoutbox.mcp.engine.McpToolSet;
import com.libreoutbox.sequences.api.dto.CreateSequenceRequest;
import com.libreoutbox.sequences.api.dto.RunResponse;
import com.libreoutbox.sequences.api.dto.RunSummaryResponse;
import com.libreoutbox.sequences.api.dto.SequenceResponse;
import com.libreoutbox.sequences.api.dto.SequenceStatsResponse;
import com.libreoutbox.sequences.api.dto.SequenceValidationResponse;
import com.libreoutbox.sequences.api.dto.SequenceVersionResponse;
import com.libreoutbox.sequences.api.dto.StartRunRequest;
import com.libreoutbox.sequences.api.dto.UpdateSequenceRequest;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.service.SequenceRunService;
import com.libreoutbox.sequences.service.SequenceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * MCP tools for sequences (automations: a trigger starts runs that walk a graph of steps for one
 * contact) and their runs, versions and statistics. Definitions are validated exactly like in the
 * REST API.
 */
@Component
@Validated
@RequiredArgsConstructor
public class SequenceTools implements McpToolSet {
    private static final String SEQUENCE_DEFINITION =
            "trigger, reentry, optional maxLifetime, start step key and steps by key";

    private final SequenceService sequences;
    private final SequenceRunService runs;

    @McpTool(
            name = "list_sequences",
            title = "List sequences",
            description =
                    "List sequences (automated journeys) with their trigger, status (DRAFT, ACTIVE,"
                            + " PAUSED, ARCHIVED) and published version.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:read')")
    public PageResponse<SequenceResponse> listSequences(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Only this status", required = false) SequenceStatus status,
            @McpToolParam(description = "A key prefix or an exact sequence id", required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String search,
            @McpToolParam(description = McpToolParams.PAGE, required = false) @Min(0) Integer page,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        return sequences.list(workspaceId, status, search, Pagination.newestFirst(page, size));
    }

    @McpTool(
            name = "get_sequence",
            title = "Get sequence",
            description = "Get a sequence with its definition (trigger and steps).",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:read')")
    public SequenceResponse getSequence(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Sequence id") @NotNull UUID sequenceId) {
        return sequences.get(workspaceId, sequenceId);
    }

    @McpTool(
            name = "start_sequence",
            title = "Start sequence run",
            description =
                    "Start a run of an active sequence for an existing contact, with optional run"
                            + " data. The sequence's reentry policy applies (CONFLICT when it"
                            + " refuses); steps may send email.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = true))
    @PreAuthorize("@authz.can('sequences:write')")
    public RunResponse startSequence(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Sequence id") @NotNull UUID sequenceId,
            @McpToolParam(description = "contact (id, email or externalId) and optional data")
                    @Valid
                    @NotNull
                    StartRunRequest run) {
        return runs.start(workspaceId, sequenceId, run);
    }

    @McpTool(
            name = "list_sequence_runs",
            title = "List sequence runs",
            description =
                    "List runs of a sequence, optionally by status (ACTIVE, WAITING, COMPLETED,"
                            + " EXITED, FAILED, EXPIRED, CANCELLED).",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:read')")
    public PageResponse<RunSummaryResponse> listSequenceRuns(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Sequence id") @NotNull UUID sequenceId,
            @McpToolParam(description = "Only this status", required = false) RunStatus status,
            @McpToolParam(description = "Zero-based page; default 0", required = false) @Min(0)
                    Integer page,
            @McpToolParam(description = "Page size 1-100; default 20", required = false)
                    @Min(1)
                    @Max(100)
                    Integer size) {
        return runs.list(workspaceId, sequenceId, status, page, size);
    }

    @McpTool(
            name = "get_sequence_run",
            title = "Get sequence run",
            description =
                    "Inspect a run: status, current step, what it waits for and the steps taken.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:read')")
    public RunResponse getSequenceRun(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Run id") @NotNull UUID runId) {
        return runs.get(workspaceId, runId);
    }

    @McpTool(
            name = "cancel_sequence_run",
            title = "Cancel sequence run",
            description =
                    "Cancel an active or waiting run; its remaining steps do not run. Emails already"
                            + " queued are not retracted. Confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:write')")
    public RunResponse cancelSequenceRun(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Run id") @NotNull UUID runId) {
        return runs.cancel(workspaceId, runId);
    }

    @McpTool(
            name = "get_sequence_stats",
            title = "Get sequence statistics",
            description = "Get run counts by status and per-step outcome counts of a sequence.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:read')")
    public SequenceStatsResponse getSequenceStats(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Sequence id") @NotNull UUID sequenceId) {
        return runs.stats(workspaceId, sequenceId);
    }

    @McpTool(
            name = "pause_sequence",
            title = "Pause sequence",
            description =
                    "Pause an active sequence: no new runs start; existing runs continue. Confirm"
                            + " with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:publish')")
    public SequenceResponse pauseSequence(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Sequence id") @NotNull UUID sequenceId) {
        return sequences.pause(workspaceId, sequenceId);
    }

    @McpTool(
            name = "resume_sequence",
            title = "Resume sequence",
            description =
                    "Resume a paused sequence so its trigger starts runs again (which may send"
                            + " email). Confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = true))
    @PreAuthorize("@authz.can('sequences:publish')")
    public SequenceResponse resumeSequence(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Sequence id") @NotNull UUID sequenceId) {
        return sequences.resume(workspaceId, sequenceId);
    }

    @McpTool(
            name = "validate_sequence",
            title = "Validate sequence definition",
            description =
                    "Check a sequence definition without saving it (read"
                            + " libreoutbox://guides/sequences first). Returns valid, errors (each"
                            + " with the step and field) and warnings for references that do not"
                            + " exist yet (templates, webhook endpoints, audiences); publishing"
                            + " fails until they do. Use it before create_sequence and"
                            + " update_sequence.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:write')")
    public SequenceValidationResponse validateSequence(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = SEQUENCE_DEFINITION) @Valid @NotNull
                    SequenceDefinition definition) {
        return sequences.validate(workspaceId, definition);
    }

    @McpTool(
            name = "create_sequence",
            title = "Create sequence draft",
            description =
                    "Create a sequence draft: key, name, optional description and the definition"
                            + " (trigger, reentry, optional maxLifetime, start step and the step"
                            + " graph; see libreoutbox://guides/sequences). Validated like"
                            + " validate_sequence; nothing runs until publish_sequence.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:write')")
    public SequenceResponse createSequence(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "key, name, optional description and definition")
                    @Valid
                    @NotNull
                    CreateSequenceRequest sequence) {
        return sequences.create(workspaceId, sequence);
    }

    @McpTool(
            name = "update_sequence",
            title = "Update sequence draft",
            description =
                    "Change a sequence's key, name, description or draft definition (the whole"
                            + " definition is replaced when given). The published version keeps"
                            + " running until publish_sequence.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:write')")
    public SequenceResponse updateSequence(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Sequence id") @NotNull UUID sequenceId,
            @McpToolParam(description = "Fields to change") @Valid @NotNull
                    UpdateSequenceRequest changes) {
        return sequences.update(workspaceId, sequenceId, changes);
    }

    @McpTool(
            name = "publish_sequence",
            title = "Publish sequence",
            description =
                    "Publish the draft as a new version and activate the sequence: its trigger"
                            + " starts runs that send real email from then on (new runs use the new"
                            + " version). Every referenced template, webhook endpoint and audience"
                            + " must exist and templates must be published. Show the user the"
                            + " trigger and steps and publish only after their explicit approval.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = true))
    @PreAuthorize("@authz.can('sequences:publish')")
    public SequenceResponse publishSequence(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Sequence id") @NotNull UUID sequenceId) {
        return sequences.publish(workspaceId, sequenceId, CurrentPrincipal.get().userId());
    }

    @McpTool(
            name = "delete_sequence",
            title = "Archive sequence",
            description =
                    "Archive a sequence: it stops starting runs and its open runs are cancelled."
                            + " Cannot be undone; confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:write')")
    public DeletedResponse deleteSequence(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Sequence id") @NotNull UUID sequenceId) {
        sequences.delete(workspaceId, sequenceId);

        return DeletedResponse.of(sequenceId);
    }

    @McpTool(
            name = "list_sequence_versions",
            title = "List sequence versions",
            description =
                    "List the published versions of a sequence with their definitions, newest"
                            + " first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('sequences:read')")
    public PageResponse<SequenceVersionResponse> listSequenceVersions(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Sequence id") @NotNull UUID sequenceId,
            @McpToolParam(description = McpToolParams.PAGE, required = false) @Min(0) Integer page,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        return sequences.versions(
                workspaceId,
                sequenceId,
                Pagination.of(page, size, Sort.by(Sort.Direction.DESC, "versionNumber")));
    }
}
