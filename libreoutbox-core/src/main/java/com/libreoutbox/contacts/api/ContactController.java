// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.api;

import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.SortPolicy;
import com.libreoutbox.common.api.dto.ErrorResponse;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.ConditionalOnNodeRole;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.security.CurrentPrincipal;
import com.libreoutbox.contacts.api.dto.ContactResponse;
import com.libreoutbox.contacts.api.dto.CreateContactRequest;
import com.libreoutbox.contacts.api.dto.UpdateContactRequest;
import com.libreoutbox.contacts.model.ContactUnsubscribedEvent.Source;
import com.libreoutbox.contacts.service.ContactService;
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

/** Contacts of the selected workspace. */
@Tag(name = "Contacts")
@RestController
@ConditionalOnNodeRole(NodeRole.API)
@RequestMapping("/v1/contacts")
@RequiredArgsConstructor
public class ContactController {
    /** Backed by ix_contacts_workspace_created and uq_contacts_email. */
    static final SortPolicy SORT = SortPolicy.newestFirst("email");

    private final ContactService contacts;

    @Operation(
            summary = "List contacts, newest first",
            description =
                    "q matches the exact contact id, the exact external id or the start of the"
                            + " email address (case-insensitive); every match is an index lookup."
                            + " Sortable by createdAt (default, descending) and email. Contacts"
                            + " grow without bound, so pages are not counted (totalElements is"
                            + " null).")
    @ApiResponse(responseCode = "200", description = "A page of contacts")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid filter or sort",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('contacts:read')")
    @GetMapping
    public PageResponse<ContactResponse> list(
            @Parameter(description = "Contact id, external id or start of the email address")
                    @RequestParam(required = false)
                    @Size(max = SearchTerm.MAX_LENGTH)
                    String q,
            @Parameter(description = "Only subscribed (true) or unsubscribed (false) contacts")
                    @RequestParam(required = false)
                    Boolean subscribed,
            @ParameterObject Pageable pageable) {
        return contacts.list(CurrentPrincipal.workspaceId(), q, subscribed, SORT.apply(pageable));
    }

    @Operation(summary = "Create a contact")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid contact",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "402",
            description = "The plan allows no more contacts (USAGE_LIMIT_REACHED)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "409",
            description = "The email address or external id is already used",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('contacts:write')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ContactResponse create(@Valid @RequestBody CreateContactRequest request) {
        return contacts.create(CurrentPrincipal.workspaceId(), request);
    }

    @Operation(summary = "Get a contact")
    @ApiResponse(responseCode = "200", description = "The contact")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('contacts:read')")
    @GetMapping("/{id}")
    public ContactResponse get(@PathVariable UUID id) {
        return contacts.get(CurrentPrincipal.workspaceId(), id);
    }

    @Operation(
            summary = "Update a contact",
            description =
                    "Partial update. Attributes are merged per top-level key and a key set to"
                            + " null removes it; an empty externalId removes the external id."
                            + " Withdrawing consent (subscribed: false) records a"
                            + " contact.unsubscribed event with source API for API keys and"
                            + " DASHBOARD for signed-in users. To record which message prompted"
                            + " it, use POST /api/v1/contacts/{id}/unsubscribe.")
    @ApiResponse(responseCode = "200", description = "The updated contact")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid update",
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
            description = "The email address or external id is already used",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('contacts:write')")
    @PatchMapping("/{id}")
    public ContactResponse update(
            @PathVariable UUID id, @Valid @RequestBody UpdateContactRequest request) {
        return contacts.update(
                CurrentPrincipal.workspaceId(),
                id,
                request,
                Source.of(CurrentPrincipal.get().type()));
    }

    @Operation(
            summary = "Erase a contact",
            description =
                    "Deletes the contact and its personal data (GDPR). The suppression of its"
                            + " address, if any, is kept.")
    @ApiResponse(responseCode = "204", description = "Erased")
    @ApiResponse(
            responseCode = "403",
            description = "Missing permission",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(
            responseCode = "404",
            description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("@authz.can('contacts:write')")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        contacts.delete(CurrentPrincipal.workspaceId(), id);
    }
}
