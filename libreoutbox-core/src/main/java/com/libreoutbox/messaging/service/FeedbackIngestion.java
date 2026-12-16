// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.messaging.entity.FeedbackInboxEntry;
import com.libreoutbox.messaging.entity.ProviderFeedbackEvent;
import com.libreoutbox.messaging.policy.UrlRedaction;
import com.libreoutbox.messaging.repository.FeedbackInboxRepository;
import com.libreoutbox.messaging.repository.ProviderFeedbackEventRepository;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.FeedbackEvent;
import com.libreoutbox.provider.api.FeedbackRejectedException;
import com.libreoutbox.provider.api.FeedbackRequest;
import com.libreoutbox.providers.model.FeedbackTarget;
import com.libreoutbox.providers.service.ProviderResolver;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Receives provider webhooks: finds the provider by the token in the URL, rate-limits it, lets the
 * provider verify and parse the call, and stores the normalized events append-only with an inbox
 * entry each, in one short transaction. Events already stored (redeliveries) are skipped, so
 * ingestion is idempotent; applying them is the feedback consumer's job, which keeps webhook
 * responses fast even for large batches. Bodies are never logged.
 */
@Slf4j
@Service
public class FeedbackIngestion {
    private static final Pattern UUID_TEXT =
            Pattern.compile(
                    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final int MAX_PROVIDER_EVENT = 50;

    private final ProviderResolver providers;
    private final FeedbackRateLimiter rateLimiter;
    private final ProviderFeedbackEventRepository events;
    private final FeedbackInboxRepository inbox;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public FeedbackIngestion(
            ProviderResolver providers,
            FeedbackRateLimiter rateLimiter,
            ProviderFeedbackEventRepository events,
            FeedbackInboxRepository inbox,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.providers = providers;
        this.rateLimiter = rateLimiter;
        this.events = events;
        this.inbox = inbox;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Verifies, parses and stores one webhook call.
     *
     * @return the number of new events
     * @throws ApiException {@code NOT_FOUND} for an unknown token, {@code RATE_LIMITED}, {@code
     *     UNAUTHENTICATED} when the provider's authenticity proof fails, {@code BAD_REQUEST} for an
     *     invalid body, or {@code SERVICE_UNAVAILABLE} for temporary verification failures
     */
    public int ingest(String token, FeedbackRequest request) {
        FeedbackTarget target =
                providers.feedbackTarget(token).orElseThrow(() -> ApiException.notFound("Webhook"));

        if (!rateLimiter.tryAcquire(target.provider().id())) {
            throw new ApiException(ErrorCode.RATE_LIMITED, ErrorCode.RATE_LIMITED.defaultMessage());
        }

        List<FeedbackEvent> parsed = parse(target, request);

        try {
            return store(target.provider(), parsed);
        } catch (DataIntegrityViolationException exception) {
            // A concurrent redelivery stored some events first; store the rest.
            return store(target.provider(), parsed);
        }
    }

    private static List<FeedbackEvent> parse(FeedbackTarget target, FeedbackRequest request) {
        try {
            return target.handler().receive(target.provider(), request);
        } catch (FeedbackRejectedException exception) {
            log.info(
                    "Provider webhook rejected for provider {}: {}",
                    target.provider().id(),
                    exception.reason());

            if (exception.reason() == FeedbackRejectedException.Reason.UNAVAILABLE) {
                throw new ApiException(
                        ErrorCode.SERVICE_UNAVAILABLE,
                        "Feedback verification temporarily unavailable.");
            }

            throw exception.reason() == FeedbackRejectedException.Reason.UNAUTHENTICATED
                    ? new ApiException(
                            ErrorCode.UNAUTHENTICATED, ErrorCode.UNAUTHENTICATED.defaultMessage())
                    : new ApiException(ErrorCode.BAD_REQUEST, "The webhook payload is invalid.");
        }
    }

    private int store(EmailConnection provider, List<FeedbackEvent> parsed) {
        if (parsed.isEmpty()) {
            return 0;
        }

        return transaction.execute(status -> {
            Set<String> seen =
                    new HashSet<>(
                            events.findStoredEventIds(
                                    provider.workspaceId(),
                                    provider.id(),
                                    parsed.stream().map(FeedbackEvent::eventId).toList()));
            Instant now = clock.instant();
            int stored = 0;

            for (FeedbackEvent event : parsed) {
                if (seen.add(event.eventId())) {
                    ProviderFeedbackEvent saved = events.save(toEntity(provider, event, now));
                    inbox.save(new FeedbackInboxEntry(saved.getId(), provider.workspaceId(), now));
                    stored++;
                }
            }

            return stored;
        });
    }

    private static ProviderFeedbackEvent toEntity(
            EmailConnection provider, FeedbackEvent event, Instant now) {
        return new ProviderFeedbackEvent(
                provider.workspaceId(),
                provider.id(),
                event.eventId(),
                event.type(),
                event.bounceType(),
                event.providerMessageId(),
                reference(event.reference()),
                event.occurredAt(),
                now,
                redact(event.url()),
                event.automated(),
                truncate(event.providerEvent()));
    }

    private static UUID reference(String reference) {
        return reference != null && UUID_TEXT.matcher(reference).matches()
                ? UUID.fromString(reference)
                : null;
    }

    private static String truncate(String value) {
        return value == null || value.length() <= MAX_PROVIDER_EVENT
                ? value
                : value.substring(0, MAX_PROVIDER_EVENT);
    }

    /** Clicked links are stored without query string and fragment, like tracked clicks. */
    static String redact(String url) {
        return url == null ? null : UrlRedaction.redact(url);
    }
}
