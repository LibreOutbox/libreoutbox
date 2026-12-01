// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.repository;

import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.events.entity.IncomingEvent;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

/** Filters of the event list. */
public final class EventSpecifications {
    private EventSpecifications() {}

    /** Events of the workspace, optionally only those with the name and of the contact. */
    public static Specification<IncomingEvent> filter(
            UUID workspaceId, String name, UUID contactId) {
        List<Specification<IncomingEvent>> specifications = new ArrayList<>();
        specifications.add((root, query, cb) -> cb.equal(root.get("workspaceId"), workspaceId));

        if (name != null && !name.isBlank()) {
            specifications.add((root, query, cb) -> cb.equal(root.get("name"), name));
        }

        if (contactId != null) {
            specifications.add((root, query, cb) -> cb.equal(root.get("contactId"), contactId));
        }

        return Specification.allOf(specifications);
    }

    /**
     * Events whose LibreOutbox id (for a UUID), client event id or correlation key equals the term;
     * everything without a term. Exact matches only, each served by an index.
     */
    public static Specification<IncomingEvent> matching(@Nullable SearchTerm term) {
        if (term == null) {
            return Specification.unrestricted();
        }

        return (root, query, cb) -> {
            Predicate byKey =
                    cb.or(
                            cb.equal(root.get("eventId"), term.value()),
                            cb.equal(root.get("correlationKey"), term.value()));

            return term.isUuid() ? cb.or(cb.equal(root.get("id"), term.uuid()), byKey) : byKey;
        };
    }

    /** Events of a contact, optionally without those whose name starts with {@code prefix}. */
    public static Specification<IncomingEvent> ofContact(
            UUID workspaceId, UUID contactId, String excludedPrefix) {
        Specification<IncomingEvent> contact = filter(workspaceId, null, contactId);

        if (excludedPrefix == null) {
            return contact;
        }

        return contact.and((root, query, cb) ->
                cb.notLike(root.get("name"), escapeLike(excludedPrefix) + "%", '\\'));
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
