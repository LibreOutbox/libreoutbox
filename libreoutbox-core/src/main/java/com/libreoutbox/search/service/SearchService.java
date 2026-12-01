// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.search.service;

import com.libreoutbox.audiences.service.AudienceService;
import com.libreoutbox.campaigns.service.CampaignService;
import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.events.service.EventService;
import com.libreoutbox.messaging.api.dto.MessageResponse;
import com.libreoutbox.messaging.model.MessageFilter;
import com.libreoutbox.messaging.service.MessageService;
import com.libreoutbox.search.api.dto.SearchHitResponse;
import com.libreoutbox.search.api.dto.SearchResponse;
import com.libreoutbox.search.model.SearchHitType;
import com.libreoutbox.search.model.SearchQueryKind;
import com.libreoutbox.sequences.service.SequenceService;
import com.libreoutbox.templates.service.TemplateService;
import com.libreoutbox.webhooks.service.WebhookEndpointService;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/**
 * The dashboard's quick search. The query is classified ({@link SearchQueryKind}) and only the
 * lookups that can match that kind run, each through the owning feature's indexed {@code q} filter
 * with at most {@code limit} rows: exact ids, exact keys and ids of messages and events, and key,
 * email and name prefixes. Types the caller may not read are skipped, so a search never reveals
 * records the caller could not list. Expected cost: at most eight small index lookups per request.
 */
@Service
@RequiredArgsConstructor
public class SearchService {
    /** Hits per type when the client asks for none. */
    public static final int DEFAULT_LIMIT = 5;

    /** Most hits per type. */
    public static final int MAX_LIMIT = 10;

    private static final Sort NEWEST_FIRST =
            Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"));

    private final ContactService contacts;
    private final MessageService messages;
    private final EventService events;
    private final CampaignService campaigns;
    private final TemplateService templates;
    private final SequenceService sequences;
    private final AudienceService audiences;
    private final WebhookEndpointService webhooks;

    /**
     * Searches the workspace.
     *
     * @param allowed whether the caller holds a permission
     * @param limit hits per type, clamped to {@code 1..MAX_LIMIT}
     */
    public SearchResponse search(
            UUID workspaceId, Predicate<Permission> allowed, String query, Integer limit) {
        SearchTerm term =
                SearchTerm.of(query)
                        .orElseThrow(() ->
                                ApiException.invalidField("q", "REQUIRED", "must not be blank"));
        SearchQueryKind kind = SearchQueryKind.of(term);
        int perType = limit == null ? DEFAULT_LIMIT : Math.clamp(limit, 1, MAX_LIMIT);
        Set<SearchHitType> types = typesFor(kind);
        Pageable page = PageRequest.of(0, perType, NEWEST_FIRST);
        String q = term.value();
        List<SearchHitResponse> hits = new ArrayList<>();

        add(
                hits,
                types,
                allowed,
                SearchHitType.CONTACT,
                Permission.CONTACTS_READ,
                () ->
                        contacts.list(workspaceId, q, null, page).items().stream()
                                .map(c ->
                                        hit(
                                                SearchHitType.CONTACT,
                                                c.id(),
                                                c.email() != null ? c.email() : c.externalId(),
                                                c.email() != null ? c.externalId() : null))
                                .toList());
        add(
                hits,
                types,
                allowed,
                SearchHitType.MESSAGE,
                Permission.MESSAGES_READ,
                () ->
                        messages
                                .list(
                                        workspaceId,
                                        new MessageFilter(
                                                term, null, null, null, null, null, null, null),
                                        CursorRequest.first(perType))
                                .items()
                                .stream()
                                .map(SearchService::messageHit)
                                .toList());
        add(
                hits,
                types,
                allowed,
                SearchHitType.EVENT,
                Permission.EVENTS_READ,
                () ->
                        events
                                .list(workspaceId, null, null, q, CursorRequest.first(perType))
                                .items()
                                .stream()
                                .map(e -> hit(SearchHitType.EVENT, e.id(), e.name(), e.eventId()))
                                .toList());
        add(
                hits,
                types,
                allowed,
                SearchHitType.CAMPAIGN,
                Permission.CAMPAIGNS_READ,
                () ->
                        campaigns.list(workspaceId, null, q, page).items().stream()
                                .map(c ->
                                        hit(
                                                SearchHitType.CAMPAIGN,
                                                c.id(),
                                                c.name(),
                                                c.status().name()))
                                .toList());
        add(
                hits,
                types,
                allowed,
                SearchHitType.TEMPLATE,
                Permission.TEMPLATES_READ,
                () ->
                        templates.list(workspaceId, null, q, page).items().stream()
                                .map(t -> hit(SearchHitType.TEMPLATE, t.id(), t.name(), t.key()))
                                .toList());
        add(
                hits,
                types,
                allowed,
                SearchHitType.SEQUENCE,
                Permission.SEQUENCES_READ,
                () ->
                        sequences.list(workspaceId, null, q, page).items().stream()
                                .map(w -> hit(SearchHitType.SEQUENCE, w.id(), w.name(), w.key()))
                                .toList());
        add(
                hits,
                types,
                allowed,
                SearchHitType.AUDIENCE,
                Permission.AUDIENCES_READ,
                () ->
                        audiences.list(workspaceId, q, true, page).items().stream()
                                .map(a -> hit(SearchHitType.AUDIENCE, a.id(), a.name(), a.key()))
                                .toList());
        add(
                hits,
                types,
                allowed,
                SearchHitType.WEBHOOK,
                Permission.SEQUENCES_READ,
                () ->
                        webhooks.list(workspaceId, q, page).items().stream()
                                .map(w -> hit(SearchHitType.WEBHOOK, w.id(), w.name(), w.key()))
                                .toList());

        return new SearchResponse(q, kind, hits);
    }

    /** The types whose indexed lookups can match a query of the kind. */
    static Set<SearchHitType> typesFor(SearchQueryKind kind) {
        return switch (kind) {
            case UUID, TOKEN -> EnumSet.allOf(SearchHitType.class);
            case EMAIL -> EnumSet.of(SearchHitType.CONTACT, SearchHitType.MESSAGE);
            case TEXT -> EnumSet.of(SearchHitType.CAMPAIGN);
        };
    }

    private static void add(
            List<SearchHitResponse> hits,
            Set<SearchHitType> types,
            Predicate<Permission> allowed,
            SearchHitType type,
            Permission permission,
            Supplier<List<SearchHitResponse>> lookup) {
        if (types.contains(type) && allowed.test(permission)) {
            hits.addAll(lookup.get());
        }
    }

    private static SearchHitResponse messageHit(MessageResponse message) {
        String label = message.subject() != null ? message.subject() : message.template();
        String secondary =
                message.recipient() == null
                        ? message.status().name()
                        : message.recipient() + " / " + message.status().name();

        return hit(SearchHitType.MESSAGE, message.id(), label, secondary);
    }

    private static SearchHitResponse hit(
            SearchHitType type, UUID id, String label, String secondaryLabel) {
        return new SearchHitResponse(type, id, label, secondaryLabel);
    }
}
