// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.api;

import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.contacts.model.ContactUnsubscribedEvent.Source;
import com.libreoutbox.messaging.api.dto.UnsubscribeContactRequest;
import com.libreoutbox.messaging.service.UnsubscribeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Unsubscribes a contact on behalf of an app that handles unsubscribe links itself. */
@Tag(name = "Contacts")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequiredArgsConstructor
public class ContactUnsubscribeController {
    private final UnsubscribeService unsubscribes;

    @Operation(
            summary = "Unsubscribe a contact",
            description =
                    "For apps that handle unsubscribe links themselves: withdraws the contact's"
                            + " marketing consent. With a messageId, the message also gets an"
                            + " UNSUBSCRIBED event and its campaign counts it, once per message,"
                            + " and the contact.unsubscribed event names it. A message that is"
                            + " unknown or was sent to another contact is ignored; the contact is"
                            + " unsubscribed all the same. Repeating the call is harmless.")
    @ApiResponse(responseCode = "204", description = "The contact is unsubscribed")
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
    @PreAuthorize("@authz.can('contacts:write')")
    @PostMapping("/v1/contacts/{id}/unsubscribe")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsubscribeContact(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) @Nullable UnsubscribeContactRequest request) {
        unsubscribes.unsubscribe(
                CurrentPrincipal.workspaceId(),
                id,
                request == null ? null : request.messageId(),
                Source.of(CurrentPrincipal.get().type()));
    }
}
