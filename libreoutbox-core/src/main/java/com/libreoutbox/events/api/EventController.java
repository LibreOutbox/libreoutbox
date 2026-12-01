// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.api;

import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.events.api.dto.EventAcceptedResponse;
import com.libreoutbox.events.api.dto.EventResponse;
import com.libreoutbox.events.api.dto.TrackEventRequest;
import com.libreoutbox.events.service.EventService;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Events of contacts in the selected workspace. */
@Tag(name = "Events")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/events")
@RequiredArgsConstructor
public class EventController {
    private final EventService events;

    @Operation(
            summary = "Report an event",
            description =
                    "Stores the event and triggers matching sequences. Idempotent per eventId: a"
                            + " retry answers 202 again without storing the event twice. Unknown"
                            + " contacts identified by email are created.")
    @ApiResponse(responseCode = "202", description = "Accepted")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid or reserved event (fieldErrors code RESERVED)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "402",
            description = "Creating the contact would exceed the plan (USAGE_LIMIT_REACHED)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "The contact id or external id is unknown",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The email belongs to a contact with a different externalId",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('events:write')")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EventAcceptedResponse track(@Valid @RequestBody TrackEventRequest request) {
        return events.record(CurrentPrincipal.workspaceId(), request);
    }

    @Operation(
            summary = "List events, most recent first",
            description =
                    "q matches the exact event id (LibreOutbox's or the client's), or the exact"
                            + " correlation key. Cursor-paged by occurrence time (events grow"
                            + " with traffic, so pages are not counted): pass page.nextCursor as"
                            + " cursor to get the next page.")
    @ApiResponse(responseCode = "200", description = "A page of events")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid filter or cursor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('events:read')")
    @GetMapping
    public PageResponse<EventResponse> list(
            @Parameter(description = "Only events with this name")
                    @RequestParam(required = false)
                    @Size(max = 100)
                    String name,
            @Parameter(description = "Only events of this contact") @RequestParam(required = false)
                    UUID contactId,
            @Parameter(description = "Event id, client event id or correlation key")
                    @RequestParam(required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String q,
            @ParameterObject @Valid CursorRequest paging) {
        return events.list(CurrentPrincipal.workspaceId(), name, contactId, q, paging);
    }
}
