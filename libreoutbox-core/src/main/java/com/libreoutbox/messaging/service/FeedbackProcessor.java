// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.messaging.config.FeedbackProperties;
import com.libreoutbox.messaging.entity.FeedbackInboxEntry;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.entity.ProviderFeedbackEvent;
import com.libreoutbox.messaging.repository.FeedbackInboxRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import com.libreoutbox.messaging.repository.ProviderFeedbackEventRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Applies stored feedback events in batches: claims due inbox entries ({@code SKIP LOCKED}, so
 * several workers share the work) and holds them for {@link #CLAIM_HOLD}, then applies each event
 * in its own transaction: finds its message by the echoed reference or by the provider message id
 * within the provider's workspace, applies it and removes the entry. An event whose message is not
 * found yet (feedback may arrive before the send outcome is stored), or whose application fails, is
 * retried with a growing delay and left unapplied after {@code max-attempts}; one failing event
 * never holds back the rest of the batch.
 */
@Slf4j
@Component
public class FeedbackProcessor {
    /**
     * How long claimed entries stay hidden from other workers; covers a batch with room to spare.
     */
    static final Duration CLAIM_HOLD = Duration.ofMinutes(5);

    private static final Duration FIRST_RETRY = Duration.ofSeconds(30);
    private static final Duration MAX_RETRY = Duration.ofHours(1);

    private final FeedbackInboxRepository inbox;
    private final ProviderFeedbackEventRepository events;
    private final MessageRepository messages;
    private final MessageFeedbackApplier applier;
    private final Clock clock;
    private final TransactionTemplate newTransaction;
    private final int batchSize;
    private final int maxAttempts;

    public FeedbackProcessor(
            FeedbackInboxRepository inbox,
            ProviderFeedbackEventRepository events,
            MessageRepository messages,
            MessageFeedbackApplier applier,
            Clock clock,
            FeedbackProperties properties,
            PlatformTransactionManager transactionManager) {
        this.inbox = inbox;
        this.events = events;
        this.messages = messages;
        this.applier = applier;
        this.clock = clock;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.batchSize = properties.batchSize();
        this.maxAttempts = properties.maxAttempts();
    }

    /**
     * Applies one batch of due events.
     *
     * @return the number of inbox entries processed
     */
    public int processBatch() {
        Instant now = clock.instant();
        Claim claim = newTransaction.execute(status -> claim(now));

        if (claim == null) {
            return 0;
        }

        for (UUID eventId : claim.eventIds()) {
            processSafely(eventId, claim.events().get(eventId), now);
        }

        return claim.eventIds().size();
    }

    private Claim claim(Instant now) {
        List<FeedbackInboxEntry> due = inbox.findDue(now, Limit.of(batchSize));
        due.forEach(entry -> entry.holdUntil(now.plus(CLAIM_HOLD)));

        List<UUID> eventIds = due.stream().map(FeedbackInboxEntry::getEventId).toList();
        Map<UUID, ProviderFeedbackEvent> byId =
                events.findAllById(eventIds).stream()
                        .collect(
                                Collectors.toMap(
                                        ProviderFeedbackEvent::getId, Function.identity()));

        return new Claim(eventIds, byId);
    }

    private void processSafely(UUID eventId, ProviderFeedbackEvent event, Instant now) {
        try {
            newTransaction.executeWithoutResult(status -> process(eventId, event, now));
        } catch (RuntimeException e) {
            log.warn(
                    "Feedback event {} failed to apply: {}", eventId, e.getClass().getSimpleName());
            retrySafely(eventId, now);
        }
    }

    private void process(UUID eventId, ProviderFeedbackEvent event, Instant now) {
        Optional<FeedbackInboxEntry> entry = inbox.findById(eventId);

        if (entry.isEmpty()) {
            return;
        }

        if (event == null) {
            log.debug("Feedback event {} left unapplied: no stored event", eventId);
            inbox.delete(entry.get());

            return;
        }

        Optional<Message> message = find(event);

        if (message.isEmpty()) {
            retry(entry.get(), now);

            return;
        }

        Instant at = event.getOccurredAt() != null ? event.getOccurredAt() : now;
        applier.apply(
                message.get(),
                event.getType(),
                event.getBounceType(),
                event.getUrl(),
                event.isAutomated(),
                at);
        inbox.delete(entry.get());
    }

    private void retrySafely(UUID eventId, Instant now) {
        try {
            newTransaction.executeWithoutResult(
                    status -> inbox.findById(eventId).ifPresent(entry -> retry(entry, now)));
        } catch (RuntimeException e) {
            log.warn(
                    "Feedback event {} could not be rescheduled: {}",
                    eventId,
                    e.getClass().getSimpleName());
        }
    }

    private void retry(FeedbackInboxEntry entry, Instant now) {
        if (entry.getAttempts() + 1 >= maxAttempts) {
            log.debug("Feedback event {} left unapplied after retries", entry.getEventId());
            inbox.delete(entry);
        } else {
            entry.postpone(now.plus(delay(entry.getAttempts())));
        }
    }

    private Optional<Message> find(ProviderFeedbackEvent event) {
        if (event.getMessageRef() != null) {
            Optional<Message> byReference =
                    messages.findLockedByIdAndWorkspaceId(
                            event.getMessageRef(), event.getWorkspaceId());

            if (byReference.isPresent()) {
                return byReference;
            }
        }

        if (event.getProviderMessageId() == null) {
            return Optional.empty();
        }

        return messages
                .findByWorkspaceIdAndProviderMessageId(
                        event.getWorkspaceId(), event.getProviderMessageId())
                .stream()
                .findFirst()
                .flatMap(found ->
                        messages.findLockedByIdAndWorkspaceId(
                                found.getId(), event.getWorkspaceId()));
    }

    private static Duration delay(int attempts) {
        Duration delay = FIRST_RETRY.multipliedBy(1L << Math.min(attempts, 10));

        return delay.compareTo(MAX_RETRY) > 0 ? MAX_RETRY : delay;
    }

    /** The claimed entries' event ids in arrival order and their stored events. */
    private record Claim(List<UUID> eventIds, Map<UUID, ProviderFeedbackEvent> events) {}
}
