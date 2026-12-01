// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.api;

import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.sequences.api.dto.RunResponse;
import com.libreoutbox.sequences.service.SequenceRunService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Individual sequence runs. */
@Tag(name = "Sequences")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/sequence-runs")
@RequiredArgsConstructor
public class SequenceRunController {
    private final SequenceRunService runs;

    @Operation(summary = "Get a run with its step history")
    @ApiResponse(responseCode = "200", description = "The run")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:read')")
    @GetMapping("/{runId}")
    public RunResponse get(@PathVariable UUID runId) {
        return runs.get(CurrentPrincipal.workspaceId(), runId);
    }

    @Operation(summary = "Cancel an active or waiting run")
    @ApiResponse(responseCode = "200", description = "The cancelled run")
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
            description = "The run has already ended",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('sequences:write')")
    @PostMapping("/{runId}/cancel")
    public RunResponse cancel(@PathVariable UUID runId) {
        return runs.cancel(CurrentPrincipal.workspaceId(), runId);
    }
}
