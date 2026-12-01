// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.mapper;

import com.libreoutbox.contacts.api.dto.ContactResponse;
import com.libreoutbox.contacts.entity.Contact;
import com.libreoutbox.contacts.model.ContactSnapshot;
import java.util.LinkedHashMap;
import java.util.Map;

/** Maps contacts to snapshots, template variables and API responses. */
public final class ContactMapper {
    private ContactMapper() {}

    public static ContactSnapshot toSnapshot(Contact contact) {
        return new ContactSnapshot(
                contact.getId(),
                contact.getWorkspaceId(),
                contact.getEmail(),
                contact.getExternalId(),
                contact.isSubscribed(),
                contact.getStatus(),
                contact.getAttributes(),
                contact.getCreatedAt(),
                contact.getUpdatedAt());
    }

    public static ContactResponse toResponse(ContactSnapshot contact) {
        return new ContactResponse(
                contact.id(),
                contact.email(),
                contact.externalId(),
                contact.subscribed(),
                contact.status(),
                contact.attributes(),
                contact.createdAt(),
                contact.updatedAt());
    }

    public static ContactResponse toResponse(Contact contact) {
        return toResponse(toSnapshot(contact));
    }

    /**
     * The {@code contact.*} variables of templates and predicates. Keys with null values (an absent
     * external id) are omitted so {@code exists} checks behave as expected.
     */
    public static Map<String, Object> toVariables(ContactSnapshot contact) {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("id", contact.id().toString());
        variables.put("email", contact.email());

        if (contact.externalId() != null) {
            variables.put("externalId", contact.externalId());
        }

        variables.put("subscribed", contact.subscribed());
        variables.put("status", contact.status().name());
        variables.put("attributes", contact.attributes());

        return variables;
    }
}
