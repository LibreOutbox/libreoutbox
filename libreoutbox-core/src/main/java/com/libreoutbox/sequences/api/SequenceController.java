// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api;

import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.sequences.api.dto.CreateSequenceRequest;
import com.libreoutbox.sequences.api.dto.RunResponse;
import com.libreoutbox.sequences.api.dto.RunSummaryResponse;
import com.libreoutbox.sequences.api.dto.SequenceResponse;
import com.libreoutbox.sequences.api.dto.SequenceStatsResponse;
import com.libreoutbox.sequences.api.dto.SequenceValidationResponse;
import com.libreoutbox.sequences.api.dto.SequenceVersionResponse;
import com.libreoutbox.sequences.api.dto.StartRunRequest;
import com.libreoutbox.sequences.api.dto.UpdateSequenceRequest;
import com.libreoutbox.sequences.api.dto.ValidateSequenceRequest;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.SequenceStatus;
import com.libreoutbox.sequences.service.SequenceRunService;
import com.libreoutbox.sequences.service.SequenceService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sequences of the selected workspace: drafts, versions, lifecycle, statistics and manual runs. */
@Tag(name = "Sequences")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/sequences")
@RequiredArgsConstructor
public class SequenceController {
    /** Backed by ix_sequences_workspace and uq_sequences_key. */
    static final SortPolicy SORT = SortPolicy.newestFirst("key");

    /** Backed by uq_sequence_versions_number. */
    static final SortPolicy VERSION_SORT =
            SortPolicy.of(Sort.by(Sort.Direction.DESC, "versionNumber"), "versionNumber");

    private final SequenceService sequences;
    private final SequenceRunService runs;

    @Operation(
            summary = "List sequences, newest first",
            description =
                    "q matches the exact sequence id or the start of its key. Sortable by"
                            + " createdAt (default, descending) and key.")
    @ApiResponse(responseCode = "200", description = "A page of sequences")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid filter or sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:read')")
    @GetMapping
    public PageResponse<SequenceResponse> list(
            @Parameter(description = "Only sequences with this status")
                    @RequestParam(required = false)
                    SequenceStatus status,
            @Parameter(description = "Sequence id or start of the key")
                    @RequestParam(required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String q,
            @ParameterObject Pageable pageable) {
        return sequences.list(CurrentPrincipal.workspaceId(), status, q, SORT.apply(pageable));
    }

    @Operation(summary = "Create a sequence draft")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid fields or definition",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The key is already used",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:write')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SequenceResponse create(@Valid @RequestBody CreateSequenceRequest request) {
        return sequences.create(CurrentPrincipal.workspaceId(), request);
    }

    @Operation(
            summary = "Validate a definition without saving it",
            description =
                    "Errors make the definition unsavable; warnings (missing templates, webhook endpoints or audiences) only block publishing.")
    @ApiResponse(responseCode = "200", description = "The validation result")
    @ApiResponse(
            responseCode = "400",
            description = "Malformed request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:write')")
    @PostMapping("/validate")
    public SequenceValidationResponse validate(
            @Valid @RequestBody ValidateSequenceRequest request) {
        return sequences.validate(CurrentPrincipal.workspaceId(), request.definition());
    }

    @Operation(summary = "Get a sequence")
    @ApiResponse(responseCode = "200", description = "The sequence")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:read')")
    @GetMapping("/{id}")
    public SequenceResponse get(@PathVariable UUID id) {
        return sequences.get(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Update a sequence draft",
            description =
                    "Omitted fields are unchanged; the published version keeps running until the draft is published.")
    @ApiResponse(responseCode = "200", description = "The updated sequence")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid fields or definition",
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
            description = "The key is already used or the sequence is archived",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:write')")
    @PatchMapping("/{id}")
    public SequenceResponse update(
            @PathVariable UUID id, @Valid @RequestBody UpdateSequenceRequest request) {
        return sequences.update(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(
            summary = "Archive a sequence",
            description = "Its active and waiting runs are cancelled; the key stays reserved.")
    @ApiResponse(responseCode = "204", description = "Archived")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:write')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        sequences.delete(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Publish the draft and activate the sequence",
            description =
                    "Creates a new version unless the draft equals the latest one. Templates, webhook endpoints and audiences must exist.")
    @ApiResponse(responseCode = "200", description = "The published sequence")
    @ApiResponse(
            responseCode = "400",
            description = "The draft or its references are invalid",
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
            description = "The sequence is archived",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:publish')")
    @PostMapping("/{id}/publish")
    public SequenceResponse publish(@PathVariable UUID id) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return sequences.publish(principal.workspaceId(), id, principal.userId());
    }

    @Operation(
            summary = "Pause an active sequence",
            description = "No new contacts are enrolled; existing runs continue.")
    @ApiResponse(responseCode = "200", description = "The paused sequence")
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
            description = "The sequence is not active",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:publish')")
    @PostMapping("/{id}/pause")
    public SequenceResponse pause(@PathVariable UUID id) {
        return sequences.pause(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(summary = "Resume a paused sequence")
    @ApiResponse(responseCode = "200", description = "The active sequence")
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
            description = "The sequence is not paused",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:publish')")
    @PostMapping("/{id}/resume")
    public SequenceResponse resume(@PathVariable UUID id) {
        return sequences.resume(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "List published versions, newest first",
            description = "Sortable by versionNumber (default, descending).")
    @ApiResponse(responseCode = "200", description = "A page of versions")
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
    @PreAuthorize("@authz.can('sequences:read')")
    @GetMapping("/{id}/versions")
    public PageResponse<SequenceVersionResponse> versions(
            @PathVariable UUID id, @ParameterObject Pageable pageable) {
        return sequences.versions(CurrentPrincipal.workspaceId(), id, VERSION_SORT.apply(pageable));
    }

    @Operation(summary = "Run and step statistics")
    @ApiResponse(responseCode = "200", description = "The statistics")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:read')")
    @GetMapping("/{id}/stats")
    public SequenceStatsResponse stats(@PathVariable UUID id) {
        return runs.stats(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Start a run for a contact",
            description =
                    "Only for active sequences with a MANUAL trigger; the contact must exist and the reentry policy applies.")
    @ApiResponse(responseCode = "201", description = "The started run")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request",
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
            description = "Not active, not manually triggered or refused by the reentry policy",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:write')")
    @PostMapping("/{id}/runs")
    @ResponseStatus(HttpStatus.CREATED)
    public RunResponse start(@PathVariable UUID id, @Valid @RequestBody StartRunRequest request) {
        return runs.start(CurrentPrincipal.workspaceId(), id, request);
    }

    @Operation(
            summary = "List runs, newest first",
            description =
                    "Cursor-paged by start time (runs grow with every enrolment, so pages are not"
                            + " counted): pass page.nextCursor as cursor to get the next page.")
    @ApiResponse(responseCode = "200", description = "A page of runs")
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
    @PreAuthorize("@authz.can('sequences:read')")
    @GetMapping("/{id}/runs")
    public PageResponse<RunSummaryResponse> runs(
            @PathVariable UUID id,
            @Parameter(description = "Only runs with this status") @RequestParam(required = false)
                    RunStatus status,
            @ParameterObject @Valid CursorRequest paging) {
        return runs.list(CurrentPrincipal.workspaceId(), id, status, paging);
    }
}
