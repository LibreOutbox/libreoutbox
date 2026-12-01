// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api;

import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.messaging.api.dto.ActivityItemResponse;
import com.libreoutbox.messaging.service.ContactActivityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The activity timeline of a contact. */
@Tag(name = "Contacts")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequiredArgsConstructor
public class ContactActivityController {
    private final ContactActivityService activity;

    @Operation(
            summary = "A contact's activity, newest first",
            description =
                    "Messages (subject and status), message events (sent, opened, clicked, ...),"
                            + " recorded events and sequence runs. Entries about a message carry"
                            + " messageId, templateKey and subject (link to the message preview)."
                            + " Cursor-paged and never counted: pass page.nextCursor as cursor.")
    @ApiResponse(responseCode = "200", description = "A page of activity entries")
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
    @PreAuthorize("@authz.can('contacts:read')")
    @GetMapping("/v1/contacts/{id}/activity")
    public PageResponse<ActivityItemResponse> activity(
            @PathVariable UUID id, @ParameterObject @Valid CursorRequest paging) {
        return activity.activity(CurrentPrincipal.workspaceId(), id, paging);
    }
}
