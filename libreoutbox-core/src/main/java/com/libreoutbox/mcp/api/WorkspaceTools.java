// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.audit.api.dto.AuditEventResponse;
import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.common.security.LibreOutboxPrincipal;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.mcp.api.dto.ConnectedWorkspaceResponse;
import com.libreoutbox.mcp.api.dto.WorkspaceContextResponse;
import com.libreoutbox.mcp.engine.McpToolParams;
import com.libreoutbox.mcp.engine.McpToolSet;
import com.libreoutbox.mcp.model.McpConnection;
import com.libreoutbox.messaging.api.dto.StatsOverviewResponse;
import com.libreoutbox.messaging.service.MessageStatsService;
import com.libreoutbox.search.api.dto.SearchResponse;
import com.libreoutbox.search.service.SearchService;
import com.libreoutbox.workspaces.service.WorkspaceService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * MCP tools about the workspaces a connection may use, their settings and statistics. {@code
 * list_workspaces} is the only tool without a workspace: it lists the workspaces the grant includes
 * and the user still belongs to, which every other tool's {@code workspaceId} must be.
 */
@Component
@Validated
@RequiredArgsConstructor
public class WorkspaceTools implements McpToolSet {
    private static final int DEFAULT_DAYS = 30;

    private final WorkspaceService workspaces;
    private final MessageStatsService stats;
    private final SearchService search;
    private final AuditService audit;

    @McpTool(
            name = "list_workspaces",
            title = "List connected workspaces",
            description =
                    "List the workspaces this connection may use, with their id, name, the user's"
                            + " role and the permissions the connection holds in each. Call it"
                            + " first: every other tool takes one of these ids as workspaceId. Ask"
                            + " the user which workspace to use when there is more than one and"
                            + " the request does not say.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.isOAuthClient()")
    public PageResponse<ConnectedWorkspaceResponse> listWorkspaces(
            @McpToolParam(description = McpToolParams.PAGE, required = false) @Min(0) Integer page,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        McpConnection connection =
                McpConnection.of(SecurityContextHolder.getContext().getAuthentication())
                        .orElseThrow(() ->
                                new ApiException(
                                        ErrorCode.UNAUTHENTICATED,
                                        ErrorCode.UNAUTHENTICATED.defaultMessage()));
        List<ConnectedWorkspaceResponse> usable =
                workspaces.listForUser(connection.userId()).stream()
                        .filter(w -> connection.mayUse(w.id()))
                        .map(w ->
                                new ConnectedWorkspaceResponse(
                                        w.id(),
                                        w.name(),
                                        w.role(),
                                        LibreOutboxPrincipal.oauthClient(
                                                        connection.userId(),
                                                        connection.grantId(),
                                                        w.id(),
                                                        w.role(),
                                                        connection.scopes())
                                                .permissions()
                                                .stream()
                                                .map(Permission::value)
                                                .sorted()
                                                .toList()))
                        .toList();
        Pageable pageable = Pagination.of(page, size, Sort.unsorted());
        int from = (int) Math.min(pageable.getOffset(), usable.size());
        int to = Math.min(from + pageable.getPageSize(), usable.size());

        return PageResponse.of(
                new PageImpl<>(usable.subList(from, to), pageable, usable.size()), w -> w);
    }

    @McpTool(
            name = "get_workspace",
            title = "Get workspace and permissions",
            description =
                    "Get a workspace's settings (name, timezone, default open and click tracking"
                            + " for marketing and transactional email, the email link templates"
                            + " for unsubscribe, tracking and provider feedback links with their"
                            + " defaults) and the permissions this connection holds there: the"
                            + " granted scopes within the user's current role. Changing workspace"
                            + " settings is left to people in the dashboard.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('workspace:read')")
    public WorkspaceContextResponse getWorkspace(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return new WorkspaceContextResponse(
                workspaces.get(workspaceId, principal.role()),
                principal.type(),
                principal.permissions().stream().map(Permission::value).sorted().toList());
    }

    @McpTool(
            name = "get_stats_overview",
            title = "Get sending statistics",
            description =
                    "Sending statistics of the last days (1-90, default 30): sent, delivered, opened,"
                            + " clicked, bounced, failed, contact count, active sequences and a daily"
                            + " series.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('stats:read')")
    public StatsOverviewResponse getStatsOverview(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Number of days 1-90; default 30", required = false)
                    @Min(1)
                    @Max(90)
                    Integer days) {
        return stats.overview(workspaceId, days == null ? DEFAULT_DAYS : days);
    }

    @McpTool(
            name = "search_workspace",
            title = "Search workspace",
            description =
                    "Quick search across contacts, emails, events, campaigns, templates, sequences"
                            + " and audiences: an email address, an id, a key or name prefix."
                            + " Returns a few hits per type (only types this connection may read)"
                            + " with their ids for the matching get_ tool.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize(
            "@authz.canAny('contacts:read', 'messages:read', 'events:read', 'campaigns:read',"
                    + " 'templates:read', 'sequences:read', 'audiences:read')")
    public SearchResponse searchWorkspace(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "The search text")
                    @NotBlank
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String query,
            @McpToolParam(description = "Hits per type 1-10; default 5", required = false)
                    @Min(1)
                    @Max(10)
                    Integer limit) {
        LibreOutboxPrincipal principal = CurrentPrincipal.get();

        return search.search(workspaceId, principal::has, query, limit);
    }

    @McpTool(
            name = "list_audit_events",
            title = "List audit log",
            description =
                    "List the workspace's audit log, newest first: who (actor with type, display"
                            + " name and, for MCP clients, the client name) did"
                            + " what (action such as template.published or"
                            + " oauth.grant.workspace_removed) to which target, and when."
                            + " Cursor-paginated: pass page.nextCursor to get the next page.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('audit:read')")
    public PageResponse<AuditEventResponse> listAuditEvents(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = McpToolParams.CURSOR, required = false) @Size(max = 200)
                    String cursor,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        return audit.list(workspaceId, new CursorRequest(cursor, size));
    }
}
