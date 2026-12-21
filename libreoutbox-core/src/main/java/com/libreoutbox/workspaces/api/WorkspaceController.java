// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.workspaces.api;

import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.workspaces.api.dto.CreateWorkspaceRequest;
import com.libreoutbox.workspaces.api.dto.UpdateWorkspaceRequest;
import com.libreoutbox.workspaces.api.dto.WorkspaceResponse;
import com.libreoutbox.workspaces.api.dto.WorkspaceSummaryResponse;
import com.libreoutbox.workspaces.service.WorkspaceAccessService;
import com.libreoutbox.workspaces.service.WorkspaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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

/** The caller's workspaces. */
@Tag(name = "Workspaces")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/workspaces")
@RequiredArgsConstructor
public class WorkspaceController {
    private final WorkspaceService workspaces;
    private final WorkspaceAccessService access;

    @Operation(summary = "List the caller's workspaces")
    @ApiResponse(responseCode = "200", description = "Workspaces")
    @ApiResponse(
            responseCode = "401",
            description = "Not signed in",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @GetMapping
    public List<WorkspaceSummaryResponse> list() {
        return workspaces.listForUser(CurrentPrincipal.userId());
    }

    @Operation(summary = "Create a workspace owned by the caller")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "402",
            description = "Workspace allowance reached",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.isUser()")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WorkspaceResponse create(@Valid @RequestBody CreateWorkspaceRequest request) {
        return workspaces.create(CurrentPrincipal.userId(), request.name(), request.timezone());
    }

    @Operation(
            summary = "Get a workspace",
            description =
                    "The workspace's settings, including its email link templates (links, null"
                            + " for defaults) and the read-only default links (linkDefaults).")
    @ApiResponse(responseCode = "200", description = "The workspace")
    @ApiResponse(
            responseCode = "403",
            description = "Not a member",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.canIn(#id, 'workspace:read')")
    @GetMapping("/{id}")
    public WorkspaceResponse get(@PathVariable UUID id) {
        return workspaces.get(id, roleOf(id));
    }

    @Operation(
            summary = "Update a workspace",
            description =
                    "Changes the name, time zone, open and click tracking defaults (tracking) or"
                            + " email link templates (links); omitted fields are unchanged."
                            + " Tracking changes apply to messages accepted afterwards. Link"
                            + " templates replace the URLs LibreOutbox puts into emails (body and"
                            + " List-Unsubscribe unsubscribe links, open pixel, click redirect) and"
                            + " shows for provider feedback webhooks; the endpoints themselves do"
                            + " not change, so the template's host must forward each request to"
                            + " the matching LibreOutbox endpoint, except unsubscribe links with a"
                            + " {contact.attributes.<key>}, which your application handles (it can"
                            + " forward {token} to POST /api/u/{token} when the link also carries"
                            + " it). Unsubscribe links may also include {message.id}, which"
                            + " only identifies the email. Within links, an omitted field"
                            + " is unchanged and null or an empty string resets the link to its"
                            + " default (linkDefaults). Invalid templates fail with"
                            + " VALIDATION_FAILED and field errors on links.<field> (codes LENGTH,"
                            + " INVALID, INSECURE_URL, PLACEHOLDER_MISSING, PLACEHOLDER_DUPLICATE,"
                            + " PLACEHOLDER_UNKNOWN, PLACEHOLDER_IN_HOST). LibreOutbox does not"
                            + " verify that the workspace owns a template's domain. Changes are"
                            + " audited (workspace.links_updated) and reach every node within 30"
                            + " seconds; links already sent keep working.")
    @ApiResponse(responseCode = "200", description = "Updated")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid request",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.canIn(#id, 'workspace:manage')")
    @PatchMapping("/{id}")
    public WorkspaceResponse update(
            @PathVariable UUID id, @Valid @RequestBody UpdateWorkspaceRequest request) {
        return workspaces.update(id, request, roleOf(id));
    }

    @Operation(summary = "Delete a workspace and all of its data")
    @ApiResponse(responseCode = "204", description = "Deleted")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.canIn(#id, 'workspace:delete')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        workspaces.delete(id);
    }

    /** The caller's role; API keys have scopes instead of a role. */
    private Role roleOf(UUID workspaceId) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return principal.isUser()
                ? access.roleOf(principal.userId(), workspaceId).orElseThrow()
                : null;
    }
}
