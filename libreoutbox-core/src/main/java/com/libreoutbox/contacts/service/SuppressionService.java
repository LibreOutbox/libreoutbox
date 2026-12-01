// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.validation.EmailAddresses;
import com.libreoutbox.contacts.api.dto.CreateSuppressionRequest;
import com.libreoutbox.contacts.api.dto.SuppressionResponse;
import com.libreoutbox.contacts.config.ContactProperties;
import com.libreoutbox.contacts.entity.Suppression;
import com.libreoutbox.contacts.mapper.SuppressionMapper;
import com.libreoutbox.contacts.model.EmailSuppressedEvent;
import com.libreoutbox.contacts.model.SuppressionReason;
import com.libreoutbox.contacts.model.SuppressionRemovedEvent;
import com.libreoutbox.contacts.repository.SuppressionRepository;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The suppression list: addresses that must not receive email because they bounced, complained or
 * were suppressed manually. Suppressions are kept when a contact is erased so the address is not
 * emailed again. Contact statuses follow suppressions through {@link EmailSuppressedEvent} and
 * {@link SuppressionRemovedEvent}.
 */
@Service
@RequiredArgsConstructor
public class SuppressionService {
    private final SuppressionRepository suppressions;
    private final ContactProperties properties;
    private final ApplicationEventPublisher events;
    private final AuditService audit;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<SuppressionResponse> list(
            UUID workspaceId, String search, Pageable pageable) {
        Slice<Suppression> page =
                search == null || search.isBlank()
                        ? suppressions.findByWorkspaceIdAndSuppressedAtIsNotNull(
                                workspaceId, pageable)
                        : suppressions
                                .findByWorkspaceIdAndSuppressedAtIsNotNullAndEmailStartingWith(
                                        workspaceId, EmailAddresses.normalize(search), pageable);

        return PageResponse.ofSlice(page, SuppressionMapper::toResponse);
    }

    /** Suppresses an address on behalf of a person or API client (upsert). */
    @Transactional
    public SuppressionResponse create(UUID workspaceId, CreateSuppressionRequest request) {
        Suppression suppression = upsert(workspaceId, request.email(), request.reason());
        suppressions.flush();
        audit.record(workspaceId, "suppression.created", "suppression", suppression.getId());

        return SuppressionMapper.toResponse(suppression);
    }

    /** Removes a suppression (and its soft-bounce count) so the address can receive email again. */
    @Transactional
    public void delete(UUID workspaceId, UUID suppressionId) {
        Suppression suppression =
                suppressions
                        .findByIdAndWorkspaceIdAndSuppressedAtIsNotNull(suppressionId, workspaceId)
                        .orElseThrow(() -> ApiException.notFound("Suppression"));
        suppressions.delete(suppression);
        events.publishEvent(new SuppressionRemovedEvent(workspaceId, suppression.getEmail()));
        audit.record(workspaceId, "suppression.deleted", "suppression", suppressionId);
    }

    @Transactional(readOnly = true)
    public boolean isSuppressed(UUID workspaceId, String email) {
        return suppressions.existsByWorkspaceIdAndEmailAndSuppressedAtIsNotNull(
                workspaceId, EmailAddresses.normalize(email));
    }

    /** The reason the address is suppressed, or empty when it may receive email. */
    @Transactional(readOnly = true)
    public Optional<SuppressionReason> activeReason(UUID workspaceId, String email) {
        return suppressions
                .findByWorkspaceIdAndEmail(workspaceId, EmailAddresses.normalize(email))
                .filter(Suppression::isActive)
                .map(Suppression::getReason);
    }

    /** The normalized addresses among {@code emails} that are suppressed (one query per batch). */
    @Transactional(readOnly = true)
    public Set<String> suppressedAmong(UUID workspaceId, Collection<String> emails) {
        if (emails.isEmpty()) {
            return Set.of();
        }

        List<String> normalized = emails.stream().map(EmailAddresses::normalize).toList();

        return suppressions
                .findByWorkspaceIdAndEmailInAndSuppressedAtIsNotNull(workspaceId, normalized)
                .stream()
                .map(Suppression::getEmail)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Suppresses an address; an existing suppression keeps its more severe reason. */
    @Transactional
    public void suppress(UUID workspaceId, String email, SuppressionReason reason) {
        upsert(workspaceId, email, reason);
    }

    /**
     * Counts a soft bounce; the address is suppressed with {@code SOFT_BOUNCE} once the configured
     * threshold ({@code libreoutbox.contacts.soft-bounce-threshold}, default 5) is reached.
     */
    @Transactional
    public void recordSoftBounce(UUID workspaceId, String email) {
        Suppression suppression = findOrNew(workspaceId, EmailAddresses.normalize(email));
        int count = suppression.countSoftBounce();

        if (!suppression.isActive() && count >= properties.softBounceThreshold()) {
            suppress(suppression, SuppressionReason.SOFT_BOUNCE);
        }

        suppressions.save(suppression);
    }

    private Suppression upsert(UUID workspaceId, String email, SuppressionReason reason) {
        Suppression suppression = findOrNew(workspaceId, EmailAddresses.normalize(email));
        suppress(suppression, reason);

        return suppressions.save(suppression);
    }

    private void suppress(Suppression suppression, SuppressionReason reason) {
        suppression.suppress(reason, clock.instant());
        events.publishEvent(
                new EmailSuppressedEvent(
                        suppression.getWorkspaceId(),
                        suppression.getEmail(),
                        suppression.getReason()));
    }

    private Suppression findOrNew(UUID workspaceId, String email) {
        Optional<Suppression> existing = suppressions.findByWorkspaceIdAndEmail(workspaceId, email);

        if (existing.isPresent()) {
            return existing.get();
        }

        return new Suppression(workspaceId, email);
    }
}
