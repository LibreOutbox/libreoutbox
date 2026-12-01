// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audit.api;

import com.libreoutbox.audit.api.dto.AuditEventResponse;
import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.CursorRequest;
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
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The audit log of the selected workspace. */
@Tag(name = "Audit log")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/audit-events")
@RequiredArgsConstructor
public class AuditController {
    private final AuditService audit;

    @Operation(
            summary = "List audit events, newest first",
            description =
                    "Cursor-paged (the audit log only grows, so pages are not counted): pass"
                            + " page.nextCursor as cursor to get the next page. Each event has a"
                            + " display-ready actor: a user (name and email), an API key (name and"
                            + " prefix), an MCP client (\"<user> via <client>\") or System;"
                            + " deleted users and keys are shown as \"Deleted user\" and"
                            + " \"Deleted API key\".")
    @ApiResponse(responseCode = "200", description = "A page of audit events")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid cursor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('audit:read')")
    @GetMapping
    public PageResponse<AuditEventResponse> list(@ParameterObject @Valid CursorRequest paging) {
        return audit.list(CurrentPrincipal.workspaceId(), paging);
    }
}
