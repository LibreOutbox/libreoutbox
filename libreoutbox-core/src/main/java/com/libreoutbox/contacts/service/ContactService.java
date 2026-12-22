// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.SearchTerm;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.validation.EmailAddresses;
import com.libreoutbox.contacts.api.dto.ContactResponse;
import com.libreoutbox.contacts.api.dto.CreateContactRequest;
import com.libreoutbox.contacts.api.dto.UpdateContactRequest;
import com.libreoutbox.contacts.entity.Contact;
import com.libreoutbox.contacts.mapper.ContactMapper;
import com.libreoutbox.contacts.model.ContactDeletedEvent;
import com.libreoutbox.contacts.model.ContactReference;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.model.ContactUnsubscribedEvent;
import com.libreoutbox.contacts.model.ContactUnsubscribedEvent.Source;
import com.libreoutbox.contacts.model.ContactUpdatedEvent;
import com.libreoutbox.contacts.model.EmailSuppressedEvent;
import com.libreoutbox.contacts.model.SuppressionReason;
import com.libreoutbox.contacts.model.SuppressionRemovedEvent;
import com.libreoutbox.contacts.policy.ContactStatusPolicy;
import com.libreoutbox.contacts.repository.ContactRepository;
import com.libreoutbox.contacts.repository.ContactSpecifications;
import com.libreoutbox.contacts.validation.AttributeRules;
import com.libreoutbox.contacts.validation.ContactReferences;
import java.time.Clock;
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
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Contacts of a workspace: the REST operations and the API other features use (templates, messages,
 * sequences, campaigns, audiences, events). Every method takes the workspace id and never reads or
 * changes contacts of another workspace.
 *
 * <p>Changes publish {@code Contact*Event}s inside the transaction; listeners that must only see
 * committed changes use {@code @TransactionalEventListener}.
 */
@Service
public class ContactService {
    private final ContactRepository contacts;
    private final ContactCreator creator;
    private final SuppressionService suppressions;
    private final ApplicationEventPublisher events;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public ContactService(
            ContactRepository contacts,
            ContactCreator creator,
            SuppressionService suppressions,
            ApplicationEventPublisher events,
            AuditService audit,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.contacts = contacts;
        this.creator = creator;
        this.suppressions = suppressions;
        this.events = events;
        this.audit = audit;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * An uncounted page of contacts; {@code q} is a {@link SearchTerm} (exact id, exact external id
     * or email prefix).
     */
    @Transactional(readOnly = true)
    public PageResponse<ContactResponse> list(
            UUID workspaceId, String q, Boolean subscribed, Pageable pageable) {
        Specification<Contact> filter =
                ContactSpecifications.filter(
                        workspaceId, SearchTerm.of(q).orElse(null), subscribed);
        Slice<Contact> page = contacts.findBy(filter, query -> query.slice(pageable));

        return PageResponse.ofSlice(page, ContactMapper::toResponse);
    }

    @Transactional
    public ContactResponse create(UUID workspaceId, CreateContactRequest request) {
        String email = EmailAddresses.normalize(request.email());
        requireEmailAvailable(workspaceId, email, null);

        if (request.externalId() != null) {
            requireExternalIdAvailable(workspaceId, request.externalId(), null);
        }

        Contact contact =
                creator.create(
                        workspaceId,
                        email,
                        request.externalId(),
                        Boolean.TRUE.equals(request.subscribed()),
                        AttributeMerge.merge(Map.of(), request.attributes()));

        return ContactMapper.toResponse(contact);
    }

    @Transactional(readOnly = true)
    public ContactResponse get(UUID workspaceId, UUID contactId) {
        return ContactMapper.toResponse(require(workspaceId, contactId));
    }

    /**
     * Partial update; see {@link UpdateContactRequest} for the semantics of each field.
     *
     * @param source who makes the change (API key, MCP or dashboard), recorded when it withdraws
     *     the contact's consent
     */
    @Transactional
    public ContactResponse update(
            UUID workspaceId, UUID contactId, UpdateContactRequest request, Source source) {
        Contact contact = requireLocked(workspaceId, contactId);
        boolean changed = changeEmail(contact, request.email());
        changed |= changeExternalId(contact, request.externalId());
        changed |= applyChanges(contact, request.attributes(), request.subscribed(), source);
        announceUpdate(contact, changed);
        contacts.flush();

        return ContactMapper.toResponse(contact);
    }

    /**
     * Erases the contact (GDPR): the row and its personal data are deleted, and listeners delete
     * what they keep about it. The suppression of its address, if any, is kept.
     */
    @Transactional
    public void delete(UUID workspaceId, UUID contactId) {
        Contact contact = requireLocked(workspaceId, contactId);
        contacts.delete(contact);
        events.publishEvent(new ContactDeletedEvent(workspaceId, contactId));
        audit.record(workspaceId, "contact.deleted", "contact", contactId);
    }

    /**
     * Finds the referenced contact, optionally creating it when it does not exist.
     *
     * <ul>
     *   <li>By id: the contact must exist; it is never created.
     *   <li>By external id alone: the contact must exist (an email address is needed to create).
     *   <li>By email, or email and external id: found by external id first, then by email; a
     *       contact found by email without an external id is linked to the given one. Missing
     *       contacts are created subscribed when {@code createIfMissing} is set.
     * </ul>
     *
     * @throws ApiException {@code VALIDATION_FAILED} for an invalid reference, {@code NOT_FOUND}
     *     when the contact does not exist and cannot be created, {@code CONFLICT} when the email
     *     belongs to a contact with a different external id, {@code USAGE_LIMIT_REACHED} when the
     *     plan allows no more contacts
     */
    public ContactSnapshot resolve(
            UUID workspaceId, ContactReference reference, boolean createIfMissing) {
        ContactReference valid = ContactReferences.validate(reference);
        Optional<ContactSnapshot> existing =
                Objects.requireNonNull(transaction.execute(status -> lookup(workspaceId, valid)));

        if (existing.isPresent()) {
            return existing.get();
        }

        if (!createIfMissing || valid.email() == null) {
            throw ApiException.notFound("Contact");
        }

        return creator.createIsolated(workspaceId, valid.email(), valid.externalId())
                .orElseGet(() ->
                        transaction.execute(status -> createdConcurrently(workspaceId, valid)));
    }

    /**
     * Finds the referenced contact in the caller's transaction or a short one of its own. Creation
     * happens after that transaction, so a caller without a transaction (the send API) never holds
     * a pooled connection while {@link ContactCreator#createIsolated} needs another one: under load
     * every pooled connection could otherwise wait for a second one.
     */
    private Optional<ContactSnapshot> lookup(UUID workspaceId, ContactReference reference) {
        if (reference.id() != null) {
            return Optional.of(ContactMapper.toSnapshot(require(workspaceId, reference.id())));
        }

        return findExisting(workspaceId, reference).map(ContactMapper::toSnapshot);
    }

    @Transactional(readOnly = true)
    public Optional<ContactSnapshot> find(UUID workspaceId, UUID contactId) {
        return contacts.findByIdAndWorkspaceId(contactId, workspaceId)
                .map(ContactMapper::toSnapshot);
    }

    /** The existing contacts among {@code contactIds}, by id (one query per batch). */
    @Transactional(readOnly = true)
    public Map<UUID, ContactSnapshot> findAll(UUID workspaceId, Collection<UUID> contactIds) {
        if (contactIds.isEmpty()) {
            return Map.of();
        }

        return contacts.findByWorkspaceIdAndIdIn(workspaceId, contactIds).stream()
                .map(ContactMapper::toSnapshot)
                .collect(Collectors.toMap(ContactSnapshot::id, Function.identity()));
    }

    /**
     * The {@code contact.*} variables of templates and predicates: {@code id}, {@code email},
     * {@code externalId} (when set), {@code subscribed}, {@code status} and {@code attributes}.
     */
    public Map<String, Object> variables(ContactSnapshot contact) {
        return ContactMapper.toVariables(contact);
    }

    /**
     * Merges attributes (a null value removes the key) and optionally changes the subscription;
     * used by the sequence {@code UPDATE_CONTACT} step. Null arguments leave the field unchanged.
     *
     * @throws ApiException {@code NOT_FOUND} for an unknown contact, {@code VALIDATION_FAILED} when
     *     the attributes or the merged result are invalid
     */
    @Transactional
    public ContactSnapshot applyUpdate(
            UUID workspaceId, UUID contactId, Map<String, Object> attributes, Boolean subscribed) {
        requireValidAttributes(attributes);
        Contact contact = requireLocked(workspaceId, contactId);
        announceUpdate(contact, applyChanges(contact, attributes, subscribed, Source.SEQUENCE));

        return ContactMapper.toSnapshot(contact);
    }

    /**
     * Withdraws marketing consent (unsubscribe link, one-click request or provider feedback);
     * repeated calls change nothing.
     *
     * @param source who withdrew the consent, so consumers can tell recipient actions from updates
     *     through the API
     * @param messageId the email that prompted it, or {@code null} when unknown
     */
    @Transactional
    public void unsubscribe(
            UUID workspaceId, UUID contactId, Source source, @Nullable UUID messageId) {
        Contact contact = requireLocked(workspaceId, contactId);
        announceUpdate(contact, changeSubscription(contact, false, source, messageId));
    }

    /** Suppresses the address after a hard bounce; a matching contact becomes {@code BOUNCED}. */
    @Transactional
    public void markBounced(UUID workspaceId, String email) {
        suppressions.suppress(workspaceId, email, SuppressionReason.HARD_BOUNCE);
    }

    /**
     * Suppresses the address after a spam complaint; a matching contact becomes {@code COMPLAINED}
     * and is unsubscribed.
     */
    @Transactional
    public void markComplained(UUID workspaceId, String email) {
        suppressions.suppress(workspaceId, email, SuppressionReason.COMPLAINT);
    }

    /** A page of contacts in any order the pageable requests (for listings and small scans). */
    @Transactional(readOnly = true)
    public Page<ContactSnapshot> page(UUID workspaceId, Pageable pageable) {
        return contacts.findByWorkspaceId(workspaceId, pageable).map(ContactMapper::toSnapshot);
    }

    /**
     * A batch of a keyset scan over all contacts in id order, starting after {@code afterId} (or at
     * the beginning when null). Unlike offset pages, the scan neither skips nor repeats contacts
     * while others are added or deleted. Batches are read as snapshots, never as managed entities.
     */
    @Transactional(readOnly = true)
    public List<ContactSnapshot> scan(UUID workspaceId, UUID afterId, int limit) {
        if (afterId == null) {
            return contacts.scanFirst(workspaceId, Limit.of(limit));
        }

        return contacts.scanAfter(workspaceId, afterId, Limit.of(limit));
    }

    @Transactional(readOnly = true)
    public long count(UUID workspaceId) {
        return contacts.countByWorkspaceId(workspaceId);
    }

    /**
     * Keeps the status of the contact with a newly suppressed address in sync: bounces mark it
     * {@code BOUNCED}, complaints mark it {@code COMPLAINED} and withdraw its consent. Runs in the
     * suppressing transaction.
     */
    @EventListener
    @Transactional
    public void onEmailSuppressed(EmailSuppressedEvent event) {
        contacts.findLockedByWorkspaceIdAndEmail(event.workspaceId(), event.email())
                .ifPresent(contact -> syncWithSuppression(contact, event.reason()));
    }

    /** Reactivates the contact whose address is no longer suppressed. */
    @EventListener
    @Transactional
    public void onSuppressionRemoved(SuppressionRemovedEvent event) {
        contacts.findLockedByWorkspaceIdAndEmail(event.workspaceId(), event.email())
                .ifPresent(contact -> syncWithSuppression(contact, null));
    }

    private Optional<Contact> findExisting(UUID workspaceId, ContactReference reference) {
        if (reference.externalId() != null) {
            Optional<Contact> byExternalId =
                    contacts.findByWorkspaceIdAndExternalId(workspaceId, reference.externalId());

            if (byExternalId.isPresent() || reference.email() == null) {
                return byExternalId;
            }
        }

        return contacts.findByWorkspaceIdAndEmail(workspaceId, reference.email())
                .map(contact -> linkExternalId(contact, reference.externalId()));
    }

    private Contact linkExternalId(Contact contact, String externalId) {
        if (externalId == null || externalId.equals(contact.getExternalId())) {
            return contact;
        }

        if (contact.getExternalId() != null) {
            throw ApiException.conflict(
                    "The email address belongs to a contact with a different externalId.");
        }

        contact.setExternalId(externalId);
        announceUpdate(contact, true);

        return contact;
    }

    private ContactSnapshot createdConcurrently(UUID workspaceId, ContactReference reference) {
        return findExisting(workspaceId, reference)
                .map(ContactMapper::toSnapshot)
                .orElseThrow(() ->
                        ApiException.conflict("The contact conflicts with an existing contact."));
    }

    private boolean applyChanges(
            Contact contact, Map<String, Object> attributes, Boolean subscribed, Source source) {
        boolean changed = mergeAttributes(contact, attributes);

        if (subscribed != null) {
            changed |= changeSubscription(contact, subscribed, source);
        }

        return changed;
    }

    private boolean mergeAttributes(Contact contact, Map<String, Object> patch) {
        if (patch == null || patch.isEmpty()) {
            return false;
        }

        Map<String, Object> merged = AttributeMerge.merge(contact.getAttributes(), patch);
        requireValidAttributes(merged);

        if (merged.equals(contact.getAttributes())) {
            return false;
        }

        contact.setAttributes(merged);

        return true;
    }

    private boolean changeEmail(Contact contact, String requested) {
        String email = EmailAddresses.normalize(requested);

        if (email == null || email.equals(contact.getEmail())) {
            return false;
        }

        requireEmailAvailable(contact.getWorkspaceId(), email, contact.getId());
        contact.setEmail(email);
        refreshStatus(contact);

        return true;
    }

    private boolean changeExternalId(Contact contact, String requested) {
        if (requested == null) {
            return false;
        }

        String externalId = requested.isEmpty() ? null : requested;

        if (Objects.equals(externalId, contact.getExternalId())) {
            return false;
        }

        if (externalId != null) {
            requireExternalIdAvailable(contact.getWorkspaceId(), externalId, contact.getId());
        }

        contact.setExternalId(externalId);

        return true;
    }

    private boolean changeSubscription(Contact contact, boolean subscribed, Source source) {
        return changeSubscription(contact, subscribed, source, null);
    }

    private boolean changeSubscription(
            Contact contact, boolean subscribed, Source source, @Nullable UUID messageId) {
        if (contact.isSubscribed() == subscribed) {
            return false;
        }

        contact.setSubscribed(subscribed);
        contact.setUnsubscribedAt(subscribed ? null : clock.instant());
        refreshStatus(contact);

        if (!subscribed) {
            events.publishEvent(
                    new ContactUnsubscribedEvent(
                            contact.getWorkspaceId(), contact.getId(), source, messageId));
        }

        return true;
    }

    /** Whether the contact withdrew its marketing consent (never subscribing is not opting out). */
    private static boolean optedOut(Contact contact) {
        return !contact.isSubscribed() && contact.getUnsubscribedAt() != null;
    }

    private void refreshStatus(Contact contact) {
        SuppressionReason suppression =
                suppressions
                        .activeReason(contact.getWorkspaceId(), contact.getEmail())
                        .orElse(null);
        contact.setStatus(ContactStatusPolicy.statusFor(optedOut(contact), suppression));
    }

    private void syncWithSuppression(Contact contact, SuppressionReason suppression) {
        boolean changed = false;

        if (ContactStatusPolicy.withdrawsConsent(suppression)) {
            changed = changeSubscription(contact, false, Source.COMPLAINT);
        }

        ContactStatus status = ContactStatusPolicy.statusFor(optedOut(contact), suppression);

        if (status != contact.getStatus()) {
            contact.setStatus(status);
            changed = true;
        }

        announceUpdate(contact, changed);
    }

    private void announceUpdate(Contact contact, boolean changed) {
        if (changed) {
            events.publishEvent(new ContactUpdatedEvent(contact.getWorkspaceId(), contact.getId()));
        }
    }

    private void requireEmailAvailable(UUID workspaceId, String email, UUID contactId) {
        boolean taken =
                contactId == null
                        ? contacts.findByWorkspaceIdAndEmail(workspaceId, email).isPresent()
                        : contacts.existsByWorkspaceIdAndEmailAndIdNot(
                                workspaceId, email, contactId);

        if (taken) {
            throw ApiException.conflict("A contact with this email address already exists.");
        }
    }

    private void requireExternalIdAvailable(UUID workspaceId, String externalId, UUID contactId) {
        boolean taken =
                contactId == null
                        ? contacts.findByWorkspaceIdAndExternalId(workspaceId, externalId)
                                .isPresent()
                        : contacts.existsByWorkspaceIdAndExternalIdAndIdNot(
                                workspaceId, externalId, contactId);

        if (taken) {
            throw ApiException.conflict("A contact with this externalId already exists.");
        }
    }

    private static void requireValidAttributes(Map<String, ?> attributes) {
        String violation = AttributeRules.violation(attributes);

        if (violation != null) {
            throw ApiException.invalidField("attributes", "INVALID", violation);
        }
    }

    private Contact require(UUID workspaceId, UUID contactId) {
        return contacts.findByIdAndWorkspaceId(contactId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Contact"));
    }

    /**
     * Locks the contact's row in the caller's transaction (for example to serialize its enrolments
     * into sequences); returns whether the contact exists.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lock(UUID workspaceId, UUID contactId) {
        return contacts.findLockedByIdAndWorkspaceId(contactId, workspaceId).isPresent();
    }

    private Contact requireLocked(UUID workspaceId, UUID contactId) {
        return contacts.findLockedByIdAndWorkspaceId(contactId, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Contact"));
    }
}
