// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.repository;

import com.libreoutbox.common.api.ListFilters;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.validation.EmailAddresses;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.MessageFilter;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;

/**
 * Filters of the message list. The messages table is the largest one (one row per email), so every
 * filter is an equality or range on an indexed column that starts with {@code workspace_id}:
 * ix_messages_workspace (created_at), ix_messages_workspace_status, ix_messages_contact,
 * ix_messages_campaign_created, ix_messages_template, ix_messages_origin, and for {@code q}
 * uq_messages_idempotency_key, ix_messages_provider_message, ix_messages_origin_ref and
 * ix_messages_recipient. Expected volume: up to hundreds of millions of rows overall and tens of
 * millions per large workspace.
 */
public final class MessageSpecifications {
    private static final String CREATED_AT = "createdAt";

    private MessageSpecifications() {}

    /** Messages of the workspace matching every given filter. */
    public static Specification<Message> filter(UUID workspaceId, MessageFilter filter) {
        return ListFilters.inWorkspace(
                workspaceId,
                ListFilters.equalTo("status", filter.status()),
                ListFilters.equalTo("contactId", filter.contactId()),
                ListFilters.equalTo("campaignId", filter.campaignId()),
                ListFilters.equalTo("templateKey", filter.templateKey()),
                ListFilters.equalTo("origin", filter.origin()),
                createdFrom(filter.from()),
                createdBefore(filter.to()),
                matching(filter.term()));
    }

    /**
     * Exact matches of the search term: the message id (a UUID), the idempotency key, the provider
     * message id, the origin reference (such as a sequence run step or a client correlation id)
     * and, for an email address, the normalized recipient.
     */
    static @Nullable Specification<Message> matching(@Nullable SearchTerm term) {
        if (term == null) {
            return null;
        }

        return (root, query, cb) -> {
            List<Predicate> any = new ArrayList<>();
            any.add(cb.equal(root.get("idempotencyKey"), term.value()));
            any.add(cb.equal(root.get("providerMessageId"), term.value()));
            any.add(cb.equal(root.get("originRef"), term.value()));

            if (term.isUuid()) {
                any.add(cb.equal(root.get("id"), term.uuid()));
            }

            if (term.isEmail()) {
                any.add(cb.equal(root.get("recipient"), EmailAddresses.normalize(term.value())));
            }

            return cb.or(any.toArray(Predicate[]::new));
        };
    }

    private static @Nullable Specification<Message> createdFrom(@Nullable Instant from) {
        return from == null
                ? null
                : (root, query, cb) -> cb.greaterThanOrEqualTo(root.<Instant>get(CREATED_AT), from);
    }

    private static @Nullable Specification<Message> createdBefore(@Nullable Instant to) {
        return to == null
                ? null
                : (root, query, cb) -> cb.lessThan(root.<Instant>get(CREATED_AT), to);
    }
}
