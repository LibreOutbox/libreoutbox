// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.repository;

import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.contacts.entity.Contact;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

/** Filters of the contact list. */
public final class ContactSpecifications {
    private ContactSpecifications() {}

    /**
     * Contacts of the workspace matching the search term and whose subscription matches {@code
     * subscribed}; null filters match everything.
     */
    public static Specification<Contact> filter(
            UUID workspaceId, @Nullable SearchTerm term, @Nullable Boolean subscribed) {
        List<Specification<Contact>> specifications = new ArrayList<>();
        specifications.add(inWorkspace(workspaceId));

        if (term != null) {
            specifications.add(matches(term));
        }

        if (subscribed != null) {
            specifications.add(subscribed(subscribed));
        }

        return Specification.allOf(specifications);
    }

    /**
     * The exact id for a UUID; otherwise the exact external id (uq_contacts_external_id) or an
     * email address starting with the term (a range scan of the email index). Email addresses are
     * stored in lower case.
     */
    static Specification<Contact> matches(SearchTerm term) {
        if (term.isUuid()) {
            return (root, query, cb) -> cb.equal(root.get("id"), term.uuid());
        }

        String emailPrefix = SearchTerm.prefixPattern(term.lowerCase());

        return (root, query, cb) ->
                cb.or(
                        cb.like(root.get("email"), emailPrefix, SearchTerm.ESCAPE),
                        cb.equal(root.get("externalId"), term.value()));
    }

    private static Specification<Contact> inWorkspace(UUID workspaceId) {
        return (root, query, cb) -> cb.equal(root.get("workspaceId"), workspaceId);
    }

    private static Specification<Contact> subscribed(boolean subscribed) {
        return (root, query, cb) -> cb.equal(root.get("subscribed"), subscribed);
    }
}
