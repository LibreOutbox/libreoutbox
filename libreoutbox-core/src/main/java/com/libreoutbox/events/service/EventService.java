// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.events.service;

import com.libreoutbox.common.api.CursorRequest;
import com.libreoutbox.common.api.KeysetCursor;
import com.libreoutbox.common.api.KeysetPages;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.config.PaginationProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.json.JsonLimits;
import com.libreoutbox.contacts.model.ContactReference;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.events.api.dto.EventAcceptedResponse;
import com.libreoutbox.events.api.dto.EventContactRequest;
import com.libreoutbox.events.api.dto.EventResponse;
import com.libreoutbox.events.api.dto.TrackEventRequest;
import com.libreoutbox.events.entity.IncomingEvent;
import com.libreoutbox.events.mapper.EventMapper;
import com.libreoutbox.events.model.EventRecorded;
import com.libreoutbox.events.repository.EventSpecifications;
import com.libreoutbox.events.repository.IncomingEventRepository;
import com.libreoutbox.events.validation.EventNames;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Event ingestion. Client events are idempotent per {@code eventId}: a retry returns the stored
 * event without storing or publishing it again, also when two retries race. Every stored event is
 * announced with an in-process {@link com.libreoutbox.events.model.EventRecorded}.
 */
@Service
public class EventService {
    /** Tolerated clock skew of clients reporting {@code occurredAt}. */
    private static final Duration MAX_FUTURE_SKEW = Duration.ofMinutes(5);

    private static final String GENERATED_PREFIX = "evt_";

    private static final String EMAIL_PREFIX = "email.";

    private static final String OCCURRED_AT = "occurredAt";

    private final IncomingEventRepository events;
    private final ContactService contacts;
    private final ApplicationEventPublisher publisher;
    private final Clock clock;
    private final PaginationProperties pagination;
    private final TransactionTemplate transaction;

    public EventService(
            IncomingEventRepository events,
            ContactService contacts,
            ApplicationEventPublisher publisher,
            Clock clock,
            PaginationProperties pagination,
            PlatformTransactionManager transactionManager) {
        this.events = events;
        this.contacts = contacts;
        this.publisher = publisher;
        this.clock = clock;
        this.pagination = pagination;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Stores a client event of a contact, creating the contact when it is identified by an email
     * address that is not known yet.
     *
     * @throws ApiException {@code VALIDATION_FAILED} for reserved names or invalid contact
     *     references, {@code NOT_FOUND} for an unknown contact id or external id
     */
    public EventAcceptedResponse record(UUID workspaceId, TrackEventRequest request) {
        requireClientName(request.name());
        Instant occurredAt = occurredAt(request.occurredAt());
        String eventId = request.eventId() == null ? generateEventId() : request.eventId();

        try {
            return transaction.execute(status -> store(workspaceId, eventId, request, occurredAt));
        } catch (DataIntegrityViolationException exception) {
            // A concurrent request stored the same eventId first: answer with its event.
            return transaction.execute(status ->
                    events.findByWorkspaceIdAndEventId(workspaceId, eventId)
                            .map(event -> EventMapper.toAccepted(event, true))
                            .orElseThrow(() -> exception));
        }
    }

    /**
     * Stores an event emitted by LibreOutbox itself (reserved names such as {@code email.opened} or
     * {@code contact.created} are allowed) in the caller's transaction.
     *
     * @param contactId the contact, or {@code null} for a workspace-level event
     * @return the id of the stored event
     */
    @Transactional
    public UUID recordSystemEvent(
            UUID workspaceId, String name, UUID contactId, Map<String, Object> data) {
        if (!EventNames.isValid(name)) {
            throw new IllegalArgumentException("Invalid event name: " + name);
        }

        Map<String, Object> payload = data == null ? Map.of() : data;
        String violation = JsonLimits.violation(payload);

        if (violation != null) {
            throw new IllegalArgumentException("Event data " + violation);
        }

        Instant now = clock.instant();
        IncomingEvent event =
                new IncomingEvent(
                        workspaceId, generateEventId(), name, contactId, null, payload, now);
        // Generated event ids never collide, so no flush is needed to detect a duplicate: the
        // insert joins the caller's JDBC batch (a delivery batch records hundreds of these). The
        // creation timestamp is only generated at the flush, so the time before saving stands in
        // for the storage time (never later than it).
        IncomingEvent saved = events.save(event);
        publisher.publishEvent(EventMapper.toRecorded(saved, now));

        return saved.getId();
    }

    /**
     * A cursor page of events, newest first, never counted. Filters use ix_events_name,
     * ix_events_contact, uq_events_event_id and ix_events_correlation; without filters
     * ix_events_workspace_occurred.
     */
    @Transactional(readOnly = true)
    public PageResponse<EventResponse> list(
            UUID workspaceId,
            @Nullable String name,
            @Nullable UUID contactId,
            @Nullable String q,
            CursorRequest paging) {
        int limit = paging.limit(pagination);
        Specification<IncomingEvent> filter =
                EventSpecifications.filter(workspaceId, name, contactId)
                        .and(EventSpecifications.matching(SearchTerm.of(q).orElse(null)))
                        .and(
                                paging.after()
                                        .map(cursor -> cursor.<IncomingEvent>after(OCCURRED_AT))
                                        .orElse(Specification.unrestricted()));

        List<IncomingEvent> rows = newest(filter, limit + 1);

        return KeysetPages.of(
                rows,
                limit,
                IncomingEvent::getOccurredAt,
                IncomingEvent::getId,
                withContactEmails(workspaceId, rows));
    }

    /**
     * The newest events of a contact before the cursor (from the newest without one), at most
     * {@code limit}; used by the contact activity timeline, which shows messages separately and can
     * leave out LibreOutbox's own {@code email.*} events.
     */
    @Transactional(readOnly = true)
    public List<EventResponse> recentForContact(
            UUID workspaceId,
            UUID contactId,
            boolean includeEmailEvents,
            @Nullable KeysetCursor before,
            int limit) {
        Specification<IncomingEvent> filter =
                EventSpecifications.ofContact(
                        workspaceId, contactId, includeEmailEvents ? null : EMAIL_PREFIX);

        if (before != null) {
            filter = filter.and(before.<IncomingEvent>after(OCCURRED_AT));
        }

        List<IncomingEvent> rows = newest(filter, limit);

        return rows.stream().map(withContactEmails(workspaceId, rows)).toList();
    }

    /** Match by storage time, independent of the client-supplied occurrence time. */
    @Transactional(readOnly = true)
    public Optional<EventRecorded> firstForWait(
            UUID workspaceId,
            UUID contactId,
            String name,
            String key,
            Instant since,
            Instant deadline,
            Collection<UUID> consumed) {
        return events.firstForWait(workspaceId, contactId, name, key, since, deadline, consumed)
                .map(EventMapper::toRecorded);
    }

    /** Maps events with their contacts' current addresses, looked up in one query. */
    private Function<IncomingEvent, EventResponse> withContactEmails(
            UUID workspaceId, Collection<IncomingEvent> rows) {
        Map<UUID, ContactSnapshot> contactsById =
                contacts.findAll(
                        workspaceId,
                        rows.stream()
                                .map(IncomingEvent::getContactId)
                                .filter(Objects::nonNull)
                                .collect(Collectors.toSet()));

        return event -> {
            ContactSnapshot contact =
                    event.getContactId() == null ? null : contactsById.get(event.getContactId());

            return EventMapper.toResponse(event, contact == null ? null : contact.email());
        };
    }

    private List<IncomingEvent> newest(Specification<IncomingEvent> filter, int limit) {
        return events.findBy(
                filter,
                query -> query.sortBy(KeysetCursor.newestFirst(OCCURRED_AT)).limit(limit).all());
    }

    /** Erases the events of a contact (called when the contact is erased). */
    @Transactional
    public void deleteForContact(UUID workspaceId, UUID contactId) {
        events.deleteByContact(workspaceId, contactId);
    }

    private EventAcceptedResponse store(
            UUID workspaceId, String eventId, TrackEventRequest request, Instant occurredAt) {
        Optional<IncomingEvent> existing = events.findByWorkspaceIdAndEventId(workspaceId, eventId);

        if (existing.isPresent()) {
            return EventMapper.toAccepted(existing.get(), true);
        }

        ContactSnapshot contact =
                contacts.resolve(workspaceId, toReference(request.contact()), true);
        IncomingEvent event =
                new IncomingEvent(
                        workspaceId,
                        eventId,
                        request.name(),
                        contact.id(),
                        request.correlationKey(),
                        request.data() == null ? Map.of() : request.data(),
                        occurredAt);

        return EventMapper.toAccepted(save(event), false);
    }

    private IncomingEvent save(IncomingEvent event) {
        Instant beforeSave = clock.instant();
        IncomingEvent saved = events.saveAndFlush(event);
        publisher.publishEvent(EventMapper.toRecorded(saved, beforeSave));

        return saved;
    }

    private Instant occurredAt(Instant requested) {
        Instant now = clock.instant();

        if (requested == null) {
            return now;
        }

        if (requested.isAfter(now.plus(MAX_FUTURE_SKEW))) {
            throw ApiException.invalidField("occurredAt", "RANGE", "must not be in the future");
        }

        return requested;
    }

    private static void requireClientName(String name) {
        if (EventNames.isReserved(name)) {
            throw ApiException.invalidField(
                    "name",
                    "RESERVED",
                    "names starting with email., contact. or system. are reserved");
        }
    }

    private static ContactReference toReference(EventContactRequest contact) {
        return new ContactReference(contact.id(), contact.email(), contact.externalId());
    }

    private static String generateEventId() {
        return GENERATED_PREFIX + UUID.randomUUID();
    }
}
