// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.api;

import com.libreoutbox.common.api.Pagination;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.contacts.api.dto.ContactResponse;
import com.libreoutbox.contacts.api.dto.CreateContactRequest;
import com.libreoutbox.contacts.api.dto.CreateSuppressionRequest;
import com.libreoutbox.contacts.api.dto.SuppressionResponse;
import com.libreoutbox.contacts.api.dto.UpdateContactRequest;
import com.libreoutbox.contacts.model.ContactReference;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactUnsubscribedEvent.Source;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.contacts.service.SuppressionService;
import com.libreoutbox.contacts.validation.ContactEmail;
import com.libreoutbox.contacts.validation.ExternalId;
import com.libreoutbox.mcp.api.dto.DeletedResponse;
import com.libreoutbox.mcp.engine.McpToolParams;
import com.libreoutbox.mcp.engine.McpToolSet;
import com.libreoutbox.messaging.api.dto.ActivityItemResponse;
import com.libreoutbox.messaging.service.ContactActivityService;
import com.libreoutbox.messaging.service.UnsubscribeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/** MCP tools for contacts and suppressions; same permissions as the REST API. */
@Component
@Validated
@RequiredArgsConstructor
public class ContactTools implements McpToolSet {
    private final ContactService contacts;
    private final SuppressionService suppressions;
    private final ContactActivityService activity;
    private final UnsubscribeService unsubscribes;

    @McpTool(
            name = "list_contacts",
            title = "List contacts",
            description =
                    "List contacts, newest first, optionally filtered by a search text (email or"
                            + " external id) and marketing consent.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:read')")
    public PageResponse<ContactResponse> listContacts(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Search text", required = false) @Size(max = 320)
                    String search,
            @McpToolParam(description = "Only (un)subscribed contacts", required = false)
                    Boolean subscribed,
            @McpToolParam(description = "Zero-based page; default 0", required = false) @Min(0)
                    Integer page,
            @McpToolParam(description = "Page size 1-100; default 20", required = false)
                    @Min(1)
                    @Max(100)
                    Integer size) {
        return contacts.list(workspaceId, search, subscribed, Pagination.newestFirst(page, size));
    }

    @McpTool(
            name = "get_contact",
            title = "Get contact",
            description =
                    "Get a contact by id: email, external id, marketing consent, status and"
                            + " attributes. Use find_contact to look up the id of an email address.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:read')")
    public ContactResponse getContact(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Contact id") @NotNull UUID contactId) {
        return contacts.get(workspaceId, contactId);
    }

    @McpTool(
            name = "find_contact",
            title = "Find contact",
            description =
                    "Find a contact by email address (case-insensitive) or external id to get its"
                            + " id for other tools. Give exactly one. Erased contacts are not found.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:read')")
    public ContactResponse findContact(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Email address", required = false) @ContactEmail
                    String email,
            @McpToolParam(description = "External id from your own system", required = false)
                    @ExternalId
                    String externalId) {
        if ((email == null) == (externalId == null)) {
            throw ApiException.invalid("Give exactly one of email or externalId.");
        }

        ContactSnapshot found =
                contacts.resolve(workspaceId, new ContactReference(null, email, externalId), false);

        return contacts.get(workspaceId, found.id());
    }

    @McpTool(
            name = "create_contact",
            title = "Create contact",
            description =
                    "Create a contact. Fails with CONFLICT when the email or external id exists;"
                            + " use upsert_contact to create or update. New contacts are not"
                            + " subscribed to marketing email: set subscribed to true only when the"
                            + " person agreed to it.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:write')")
    public ContactResponse createContact(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Email, optional externalId, subscribed and attributes")
                    @Valid
                    @NotNull
                    CreateContactRequest contact) {
        return contacts.create(workspaceId, contact);
    }

    @McpTool(
            name = "upsert_contact",
            title = "Create or update contact",
            description =
                    "Create a contact, or update the one with the same external id (preferred stable"
                            + " identity), otherwise the same email. Attributes are merged per key"
                            + " (null removes a key). Never clears an address suppression. Omitting"
                            + " subscribed keeps an existing contact's consent; a new contact is not"
                            + " subscribed unless subscribed is true, which needs the person's"
                            + " agreement.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:write')")
    public ContactResponse upsertContact(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Email, optional externalId, subscribed and attributes")
                    @Valid
                    @NotNull
                    CreateContactRequest contact) {
        Optional<ContactSnapshot> existing = existing(workspaceId, contact);

        if (existing.isEmpty()) {
            return contacts.create(workspaceId, contact);
        }

        return contacts.update(
                workspaceId,
                existing.get().id(),
                new UpdateContactRequest(
                        contact.email(),
                        contact.externalId(),
                        contact.subscribed(),
                        contact.attributes()),
                Source.MCP);
    }

    @McpTool(
            name = "update_contact",
            title = "Update contact",
            description =
                    "Change a contact: email, externalId (empty string removes it), subscribed"
                            + " (marketing consent; transactional email is unaffected) and attributes"
                            + " merged per key (null removes a key). To unsubscribe a contact because"
                            + " of an email they received, use unsubscribe_contact.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:write')")
    public ContactResponse updateContact(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Contact id") @NotNull UUID contactId,
            @McpToolParam(description = "Fields to change") @Valid @NotNull
                    UpdateContactRequest changes) {
        return contacts.update(workspaceId, contactId, changes, Source.MCP);
    }

    @McpTool(
            name = "unsubscribe_contact",
            title = "Unsubscribe contact",
            description =
                    "Withdraw a contact's marketing consent because the person asked for it;"
                            + " transactional email is unaffected. Give the messageId of the email"
                            + " that prompted it when known (list_emails finds it): that email then"
                            + " shows the unsubscribe and its campaign counts it, once. A messageId"
                            + " that is unknown or was sent to another contact is ignored; the"
                            + " contact is unsubscribed all the same.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = true))
    @PreAuthorize("@authz.can('contacts:write')")
    public ContactResponse unsubscribeContact(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Contact id") @NotNull UUID contactId,
            @McpToolParam(description = "The email that prompted it", required = false)
                    UUID messageId) {
        unsubscribes.unsubscribe(workspaceId, contactId, messageId, Source.MCP);

        return contacts.get(workspaceId, contactId);
    }

    @McpTool(
            name = "delete_contact",
            title = "Erase contact",
            description =
                    "Erase a contact and its personal data and events (GDPR) and end its sequence"
                            + " runs. Cannot be undone; the address stays suppressed if it was."
                            + " Confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:write')")
    public DeletedResponse deleteContact(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Contact id") @NotNull UUID contactId) {
        contacts.delete(workspaceId, contactId);

        return DeletedResponse.of(contactId);
    }

    @McpTool(
            name = "get_contact_activity",
            title = "Get contact activity",
            description =
                    "A contact's timeline, newest first: messages, delivery and engagement events,"
                            + " custom events and sequence runs.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:read')")
    public PageResponse<ActivityItemResponse> getContactActivity(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Contact id") @NotNull UUID contactId,
            @McpToolParam(description = "Zero-based page; default 0", required = false) @Min(0)
                    Integer page,
            @McpToolParam(description = "Page size 1-100; default 20", required = false)
                    @Min(1)
                    @Max(100)
                    Integer size) {
        return activity.activity(workspaceId, contactId, page, size);
    }

    @McpTool(
            name = "list_suppressions",
            title = "List suppressed addresses",
            description =
                    "List suppressed addresses (hard bounces, repeated soft bounces, complaints,"
                            + " manual), which receive no email at all.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = true,
                            destructiveHint = false,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:read')")
    public PageResponse<SuppressionResponse> listSuppressions(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Search text", required = false) @Size(max = 320)
                    String search,
            @McpToolParam(description = "Zero-based page; default 0", required = false) @Min(0)
                    Integer page,
            @McpToolParam(description = "Page size 1-100; default 20", required = false)
                    @Min(1)
                    @Max(100)
                    Integer size) {
        return suppressions.list(
                workspaceId,
                search,
                Pagination.of(page, size, Sort.by(Sort.Direction.DESC, "suppressedAt", "id")));
    }

    @McpTool(
            name = "suppress_address",
            title = "Suppress address",
            description =
                    "Suppress an email address so it receives no email (reason MANUAL, HARD_BOUNCE,"
                            + " SOFT_BOUNCE or COMPLAINT). Only record verified reasons.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = true,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:write')")
    public SuppressionResponse suppressAddress(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Email and reason") @Valid @NotNull
                    CreateSuppressionRequest suppression) {
        return suppressions.create(workspaceId, suppression);
    }

    @McpTool(
            name = "remove_suppression",
            title = "Remove suppression",
            description =
                    "Remove a suppression so the address can receive email again; reactivates the"
                            + " matching contact. Confirm with the user first.",
            annotations =
                    @McpTool.McpAnnotations(
                            readOnlyHint = false,
                            destructiveHint = true,
                            idempotentHint = false,
                            openWorldHint = false))
    @PreAuthorize("@authz.can('contacts:write')")
    public DeletedResponse removeSuppression(
            @McpToolParam(description = McpToolParams.WORKSPACE_ID) @NotNull UUID workspaceId,
            @McpToolParam(description = "Suppression id") @NotNull UUID suppressionId) {
        suppressions.delete(workspaceId, suppressionId);

        return DeletedResponse.of(suppressionId);
    }

    private Optional<ContactSnapshot> existing(UUID workspaceId, CreateContactRequest contact) {
        try {
            return Optional.of(
                    contacts.resolve(
                            workspaceId,
                            new ContactReference(null, contact.email(), contact.externalId()),
                            false));
        } catch (ApiException exception) {
            if (exception.code() == ErrorCode.NOT_FOUND) {
                return Optional.empty();
            }

            throw exception;
        }
    }
}
