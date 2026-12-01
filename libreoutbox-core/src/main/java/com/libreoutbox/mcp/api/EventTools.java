// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.events.api.dto.EventAcceptedResponse;
import com.libreoutbox.events.api.dto.EventResponse;
import com.libreoutbox.events.api.dto.TrackEventRequest;
import com.libreoutbox.events.service.EventService;
import com.libreoutbox.mcp.engine.McpToolParams;
import com.libreoutbox.mcp.engine.McpToolSet;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/** MCP tools for custom contact events, which trigger and resume sequences. */
@Component
@Validated
@RequiredArgsConstructor
public class EventTools implements McpToolSet {
    private final EventService events;

    @McpTool(
            name = "track_event",
            title = "Track custom event",
            description =
                    "Record a custom event for a contact (by id, email or externalId; unknown emails"
                            + " create the contact). Sequences triggered by or waiting for the event"
                            + " run asynchronously. Reuse eventId for retries; names starting with"
                            + " email., contact. or system. are reserved.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = true))
    @PreAuthorize("@authz.can('events:write')")
    public EventAcceptedResponse trackEvent(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(
                            description =
                                    "name, contact, optional eventId, correlationKey, data and"
                                            + " occurredAt")
                    @Valid
                    @NotNull
                    TrackEventRequest event) {
        return events.record(workspaceId, event);
    }

    @McpTool(
            name = "list_events",
            title = "List events",
            description =
                    "List recorded events, newest first, optionally by name, contact or a search"
                            + " (event id, client event id or correlation key). Cursor-paginated:"
                            + " pass page.nextCursor to get the next page.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('events:read')")
    public PageResponse<EventResponse> listEvents(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Only this event name", required = false) @Size(max = 100)
                    String name,
            @McpToolParam(description = "Only this contact", required = false) UUID contactId,
            @McpToolParam(description = "Search text (exact match)", required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String search,
            @McpToolParam(description = McpToolParams.CURSOR, required = false) @Size(max = 200)
                    String cursor,
            @McpToolParam(description = McpToolParams.SIZE, required = false) @Min(1) @Max(100)
                    Integer size) {
        return events.list(workspaceId, name, contactId, search, new CursorRequest(cursor, size));
    }
}
