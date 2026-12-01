// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.entity.DeliveryAttempt;
import com.libreoutbox.messaging.entity.DeliveryQueueEntry;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.AttemptOutcome;
import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.model.DeliveryOutcome;
import com.libreoutbox.messaging.model.LaneBatch;
import com.libreoutbox.messaging.model.MessageEventType;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.repository.DeliveryAttemptRepository;
import com.libreoutbox.messaging.repository.DeliveryLaneRepository;
import com.libreoutbox.messaging.repository.DeliveryQueueRepository;
import com.libreoutbox.messaging.repository.MessageRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records the outcomes of a batch in one transaction: message states, attempts, message events,
 * {@code email.*} events, counters and the queue entries (deleted when final, rescheduled on
 * retries). Only entries still held with the batch's claim token are touched, so a worker whose
 * lease expired (and whose batch another worker took over) changes nothing. Inserts are batched by
 * Hibernate (UUIDv7 ids are generated in the application).
 */
@Component
public class DeliveryOutcomes {
    private final MessageRepository messages;
    private final DeliveryQueueRepository queue;
    private final DeliveryLaneRepository lanes;
    private final DeliveryAttemptRepository attempts;
    private final MessageEventRecorder events;
    private final EmailSystemEvents systemEvents;
    private final ContactService contacts;
    private final MessageCounters counters;
    private final Clock clock;
    private final int maxAttempts;

    public DeliveryOutcomes(
            MessageRepository messages,
            DeliveryQueueRepository queue,
            DeliveryLaneRepository lanes,
            DeliveryAttemptRepository attempts,
            MessageEventRecorder events,
            EmailSystemEvents systemEvents,
            ContactService contacts,
            MessageCounters counters,
            Clock clock,
            LibreOutboxProperties properties) {
        this.messages = messages;
        this.queue = queue;
        this.lanes = lanes;
        this.attempts = attempts;
        this.events = events;
        this.systemEvents = systemEvents;
        this.contacts = contacts;
        this.counters = counters;
        this.clock = clock;
        this.maxAttempts = properties.delivery().maxAttempts();
    }

    /**
     * Records the outcomes.
     *
     * @param deliveryFeedback whether the provider reports deliveries later; otherwise a sent
     *     message also counts as delivered
     */
    @Transactional
    public void record(LaneBatch batch, List<DeliveryOutcome> outcomes, boolean deliveryFeedback) {
        List<UUID> ids = outcomes.stream().map(DeliveryOutcome::messageId).toList();

        if (ids.isEmpty()) {
            return;
        }

        Map<UUID, DeliveryQueueEntry> held =
                byId(queue.findClaimed(ids, batch.claimToken()), DeliveryQueueEntry::getMessageId);
        Map<UUID, Message> found = byId(messages.findAllById(held.keySet()), Message::getId);
        Instant now = clock.instant();
        List<UUID> finished = new ArrayList<>();

        for (DeliveryOutcome outcome : outcomes) {
            DeliveryQueueEntry entry = held.get(outcome.messageId());

            if (entry != null
                    && apply(
                            outcome,
                            entry,
                            found.get(outcome.messageId()),
                            deliveryFeedback,
                            now)) {
                finished.add(entry.getMessageId());
            }
        }

        if (!finished.isEmpty()) {
            queue.deleteByMessageIds(finished);
        }

        wakeLane(batch, held.values(), finished, now);
    }

    /**
     * Moves the lane earlier than the lease-based due time its claim gave it. Retried and released
     * entries become due on their own schedule. When entries finished, the lane is woken now:
     * messages enqueued while the claim ran were not visible to it, and their enqueue did not wake
     * the lane because it was still due, so without this they waited until the claimed entries'
     * lease ended (found by the load test). The update writes nothing when the lane is already due.
     */
    private void wakeLane(
            LaneBatch batch,
            Collection<DeliveryQueueEntry> held,
            List<UUID> finished,
            Instant now) {
        if (!finished.isEmpty()) {
            lanes.wake(batch.providerId(), now);

            return;
        }

        held.stream()
                .filter(entry -> entry.getClaimToken() == null)
                .map(DeliveryQueueEntry::getAvailableAt)
                .min(Comparator.naturalOrder())
                .ifPresent(earliest -> lanes.wake(batch.providerId(), earliest));
    }

    /** Applies one outcome; returns whether the entry is done. */
    private boolean apply(
            DeliveryOutcome outcome,
            DeliveryQueueEntry entry,
            Message message,
            boolean deliveryFeedback,
            Instant now) {
        if (message == null || outcome instanceof DeliveryOutcome.Dropped) {
            return true;
        }

        return switch (outcome) {
            case DeliveryOutcome.Sent sent -> {
                sent(message, entry, sent, deliveryFeedback, now);
                yield true;
            }
            case DeliveryOutcome.Retry retry -> retry(message, entry, retry, now);
            case DeliveryOutcome.Stopped stopped -> {
                stop(message, entry, stopped, now);
                yield true;
            }
            case DeliveryOutcome.Released released -> {
                entry.release(now, false);
                yield false;
            }
            case DeliveryOutcome.Dropped dropped -> true;
        };
    }

    private void sent(
            Message message,
            DeliveryQueueEntry entry,
            DeliveryOutcome.Sent sent,
            boolean deliveryFeedback,
            Instant now) {
        recordAttempt(message, entry, AttemptOutcome.SENT, null);
        message.useContent(sent.content());
        message.markSent(sent.providerMessageId(), now, entry.getAttempts());
        events.record(message, MessageEventType.SENT, now);
        systemEvents.record(EmailSystemEvents.SENT, message);
        counters.count(message.getWorkspaceId(), message.getCampaignId(), CounterMetric.SENT);

        if (!deliveryFeedback) {
            counters.count(
                    message.getWorkspaceId(), message.getCampaignId(), CounterMetric.DELIVERED);
        }
    }

    private boolean retry(
            Message message, DeliveryQueueEntry entry, DeliveryOutcome.Retry retry, Instant now) {
        if (retry.countAttempt() && entry.getAttempts() >= maxAttempts) {
            stop(
                    message,
                    entry,
                    new DeliveryOutcome.Stopped(
                            message.getId(),
                            MessageStatus.FAILED,
                            retry.errorCode(),
                            AttemptOutcome.FAILED),
                    now);

            return true;
        }

        if (retry.countAttempt()) {
            recordAttempt(message, entry, AttemptOutcome.RETRY, retry.errorCode());
        }

        Instant next = now.plus(retry.delay());
        entry.release(next, retry.countAttempt());
        message.retryAt(next, retry.errorCode(), entry.getAttempts());

        return false;
    }

    private void stop(
            Message message,
            DeliveryQueueEntry entry,
            DeliveryOutcome.Stopped stopped,
            Instant now) {
        if (stopped.attempt() != null) {
            recordAttempt(message, entry, stopped.attempt(), stopped.errorCode());
        }

        switch (stopped.status()) {
            case SUPPRESSED -> {
                message.suppress(stopped.errorCode());
                events.record(message, MessageEventType.SUPPRESSED, now);
                counters.count(
                        message.getWorkspaceId(),
                        message.getCampaignId(),
                        CounterMetric.SUPPRESSED);
            }
            case CANCELLED -> {
                message.cancel(stopped.errorCode());
                events.record(message, MessageEventType.CANCELLED, now);
                counters.count(
                        message.getWorkspaceId(), message.getCampaignId(), CounterMetric.CANCELLED);
            }
            default -> fail(message, entry, stopped, now);
        }
    }

    private void fail(
            Message message,
            DeliveryQueueEntry entry,
            DeliveryOutcome.Stopped stopped,
            Instant now) {
        message.fail(stopped.errorCode(), entry.getAttempts());
        counters.count(message.getWorkspaceId(), message.getCampaignId(), CounterMetric.FAILED);

        if (stopped.attempt() == AttemptOutcome.BOUNCED) {
            events.record(message, MessageEventType.BOUNCED, now);
            systemEvents.record(EmailSystemEvents.BOUNCED, message);
            counters.count(
                    message.getWorkspaceId(), message.getCampaignId(), CounterMetric.BOUNCED);
            markBounced(message);
        } else {
            events.record(message, MessageEventType.FAILED, now);
            systemEvents.record(EmailSystemEvents.FAILED, message);
        }
    }

    /** Marks the recipient's contact bounced; an erased message has no recipient left. */
    private void markBounced(Message message) {
        if (message.getRecipient() != null) {
            contacts.markBounced(message.getWorkspaceId(), message.getRecipient());
        }
    }

    private void recordAttempt(
            Message message, DeliveryQueueEntry entry, AttemptOutcome outcome, String errorCode) {
        attempts.save(
                new DeliveryAttempt(
                        message.getWorkspaceId(),
                        message.getId(),
                        entry.getAttempts(),
                        outcome,
                        errorCode));
    }

    private static <T> Map<UUID, T> byId(Iterable<T> values, Function<T, UUID> id) {
        List<T> list = new ArrayList<>();
        values.forEach(list::add);

        return list.stream().collect(Collectors.toMap(id, Function.identity()));
    }
}
