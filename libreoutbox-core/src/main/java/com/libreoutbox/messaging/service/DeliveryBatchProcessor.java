// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.common.links.EmailLinks;
import com.libreoutbox.common.links.WorkspaceEmailLinks;
import com.libreoutbox.messaging.entity.Message;
import com.libreoutbox.messaging.model.AttemptOutcome;
import com.libreoutbox.messaging.model.DeliveryOutcome;
import com.libreoutbox.messaging.model.LaneBatch;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.model.TrackingMode;
import com.libreoutbox.messaging.policy.RetryPolicy;
import com.libreoutbox.messaging.service.DeliveryPreparation.Prepared;
import com.libreoutbox.messaging.service.DeliveryPreparation.Ready;
import com.libreoutbox.messaging.service.MessageContentBuilder.BuiltEmail;
import com.libreoutbox.messaging.service.MessageContentBuilder.UnsubscribeLinks;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendFailure;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.providers.provider.EmailProviders;
import com.libreoutbox.templates.model.RenderRequest;
import com.libreoutbox.templates.model.RenderResult;
import com.libreoutbox.templates.service.TemplateRenderingService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Delivers one claimed lane batch: prepares it (one read-only transaction), renders it per template
 * revision through {@link TemplateRenderingService#renderBatch}, sends it through the provider's
 * type implementation in batches of its size outside any transaction, and records every outcome in
 * one short transaction. Nothing per message talks to the database on its own.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeliveryBatchProcessor {
    public static final String RENDER_FAILED = "RENDER_FAILED";
    public static final String CONTENT_TOO_LARGE = "CONTENT_TOO_LARGE";
    public static final String INVALID_MESSAGE = "INVALID_MESSAGE";

    /** Delay when the renderer is unavailable and gave no delay of its own. */
    static final Duration RENDERER_RETRY_DELAY = Duration.ofSeconds(30);

    /** RFC 8058 one-click unsubscribe. */
    static final String ONE_CLICK = "List-Unsubscribe=One-Click";

    private final DeliveryPreparation preparation;
    private final TemplateRenderingService templates;
    private final MessageContentBuilder contentBuilder;
    private final EmailLinks links;
    private final EmailProviders providerTypes;
    private final DeliveryOutcomes outcomes;
    private final RetryPolicy retryPolicy;
    private final Clock clock;

    /** A rendered message waiting for its send result. */
    private record Pending(Ready ready, BuiltEmail built, OutboundEmail email) {}

    /**
     * Processes the batch; when {@code stopping} becomes true before sending (shutdown), the
     * remaining messages are released without counting an attempt.
     */
    public void process(LaneBatch batch, BooleanSupplier stopping) {
        Prepared prepared = preparation.prepare(batch);
        List<DeliveryOutcome> results = new ArrayList<>(prepared.decided());
        List<Pending> pending = render(prepared, results);

        if (stopping.getAsBoolean()) {
            pending.forEach(item ->
                    results.add(new DeliveryOutcome.Released(item.ready().message().getId())));
        } else if (!pending.isEmpty()) {
            send(prepared.provider(), pending, results);
        }

        outcomes.record(batch, results, deliveryFeedback(prepared.provider()));
    }

    private List<Pending> render(Prepared prepared, List<DeliveryOutcome> results) {
        Map<UUID, List<Ready>> byRevision = new LinkedHashMap<>();
        Instant now = clock.instant();
        prepared.ready().stream()
                .filter(ready -> !expired(ready, now, results))
                .forEach(ready ->
                        byRevision
                                .computeIfAbsent(
                                        ready.message().getTemplateRevisionId(),
                                        id -> new ArrayList<>())
                                .add(ready));
        List<Pending> pending = new ArrayList<>();
        byRevision.forEach((revisionId, group) ->
                renderGroup(prepared.provider(), revisionId, group, pending, results));

        return pending;
    }

    private record RenderInput(Ready ready, MessageTokens tokens, UnsubscribeLinks unsubscribe) {}

    private void renderGroup(
            EmailConnection provider,
            UUID revisionId,
            List<Ready> group,
            List<Pending> pending,
            List<DeliveryOutcome> results) {
        List<RenderInput> inputs = new ArrayList<>();
        List<RenderRequest> requests = new ArrayList<>();
        UUID workspaceId = group.get(0).message().getWorkspaceId();
        // Resolved once per group (cached per workspace), never per message.
        WorkspaceEmailLinks urls = links.forWorkspace(workspaceId);

        for (Ready ready : group) {
            MessageTokens generated = MessageTokens.generate();
            Optional<UnsubscribeLinks> resolved =
                    contentBuilder.unsubscribeLinks(
                            ready.message(), generated, urls, ready.contact().attributes());

            // Only marketing messages fail; transactional ones go out without the opt-out links.
            if (resolved.isEmpty()) {
                results.add(
                        new DeliveryOutcome.Stopped(
                                ready.message().getId(),
                                MessageStatus.FAILED,
                                "UNSUBSCRIBE_ATTRIBUTE_INVALID",
                                null));
                continue;
            }

            inputs.add(new RenderInput(ready, generated, resolved.get()));
            requests.add(
                    new RenderRequest(
                            ready.message().getId(),
                            contentBuilder.variables(
                                    ready.message(), ready.contact(), resolved.get().body())));
        }

        if (requests.isEmpty()) {
            return;
        }

        List<RenderResult> rendered = templates.renderBatch(workspaceId, revisionId, requests);

        for (int index = 0; index < inputs.size(); index++) {
            RenderInput input = inputs.get(index);
            toPending(provider, input, rendered.get(index), urls)
                    .ifPresentOrElse(
                            pending::add, () -> results.add(failure(input.ready(), rendered)));
        }
    }

    private Optional<Pending> toPending(
            EmailConnection provider,
            RenderInput input,
            RenderResult result,
            WorkspaceEmailLinks urls) {
        Ready ready = input.ready();
        if (!result.succeeded()) {
            return Optional.empty();
        }

        return contentBuilder
                .build(result.email(), ready.message(), input.tokens(), urls, input.unsubscribe())
                .flatMap(built ->
                        outbound(provider, ready.message(), built, urls)
                                .map(email -> new Pending(ready, built, email)));
    }

    /**
     * Why a message could not be rendered into an email. An unavailable renderer only delays the
     * message: it is retried later without using up an attempt.
     */
    private static DeliveryOutcome failure(Ready ready, List<RenderResult> rendered) {
        UUID id = ready.message().getId();
        Optional<RenderResult> result =
                rendered.stream().filter(candidate -> candidate.id().equals(id)).findFirst();

        if (result.isPresent() && result.get().retryable()) {
            return new DeliveryOutcome.Retry(
                    id, result.get().errorCode(), retryDelay(result.get()), false);
        }

        String code =
                result.map(found -> found.succeeded() ? CONTENT_TOO_LARGE : found.errorCode())
                        .orElse(RENDER_FAILED);

        if (RenderResult.TEMPLATE_UNAVAILABLE.equals(code)) {
            code = DeliveryPreparation.TEMPLATE_DELETED;
        }

        return new DeliveryOutcome.Stopped(id, MessageStatus.FAILED, code, null);
    }

    private static Duration retryDelay(RenderResult result) {
        return result.retryAfter() == null ? RENDERER_RETRY_DELAY : result.retryAfter();
    }

    private static Optional<OutboundEmail> outbound(
            EmailConnection provider, Message message, BuiltEmail built, WorkspaceEmailLinks urls) {
        try {
            return Optional.of(
                    OutboundEmail.from(
                            provider,
                            message.getId().toString(),
                            message.getRecipient(),
                            built.content().subject(),
                            built.html(),
                            built.text(),
                            headers(message, provider, built),
                            message.getOpenTracking() == TrackingMode.PROVIDER,
                            message.getClickTracking() == TrackingMode.PROVIDER,
                            urls::isOwn));
        } catch (IllegalArgumentException exception) {
            log.info("Message {} could not be built: {}", message.getId(), exception.getMessage());

            return Optional.empty();
        }
    }

    private static Map<String, String> headers(
            Message message, EmailConnection provider, BuiltEmail built) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(
                OutboundEmail.MESSAGE_ID,
                "<" + message.getId() + "@" + OutboundEmail.domainOf(provider.fromEmail()) + ">");

        if (built.listUnsubscribeUrl() != null) {
            headers.put(OutboundEmail.LIST_UNSUBSCRIBE, "<" + built.listUnsubscribeUrl() + ">");
            headers.put(OutboundEmail.LIST_UNSUBSCRIBE_POST, ONE_CLICK);
        }

        return headers;
    }

    private static boolean expired(Ready ready, Instant now, List<DeliveryOutcome> results) {
        Instant deadline = ready.message().getExpiresAt();
        if (deadline == null || deadline.isAfter(now)) {
            return false;
        }

        results.add(
                new DeliveryOutcome.Stopped(
                        ready.message().getId(), MessageStatus.CANCELLED, "MESSAGE_EXPIRED", null));
        return true;
    }

    private void send(
            EmailConnection provider, List<Pending> pending, List<DeliveryOutcome> results) {
        // Rendering can span the deadline. Check again immediately before submission.
        Instant now = clock.instant();
        pending.removeIf(item -> expired(item.ready(), now, results));
        if (pending.isEmpty()) {
            return;
        }

        List<SendResult> sent =
                providerTypes.send(provider, pending.stream().map(Pending::email).toList());

        for (int index = 0; index < pending.size(); index++) {
            results.add(toOutcome(pending.get(index), sent.get(index)));
        }
    }

    private DeliveryOutcome toOutcome(Pending pending, SendResult result) {
        UUID id = pending.ready().message().getId();

        return switch (result) {
            case SendResult.Accepted accepted ->
                    new DeliveryOutcome.Sent(
                            id, accepted.providerMessageId(), pending.built().content());
            case SendResult.Failed failed ->
                    failed(id, pending.ready().attempts(), failed.failure());
        };
    }

    private DeliveryOutcome failed(UUID id, int attempts, SendFailure failure) {
        return switch (failure.kind()) {
            case RECIPIENT_REJECTED ->
                    new DeliveryOutcome.Stopped(
                            id, MessageStatus.FAILED, failure.code(), AttemptOutcome.BOUNCED);
            case PERMANENT ->
                    new DeliveryOutcome.Stopped(
                            id, MessageStatus.FAILED, failure.code(), AttemptOutcome.FAILED);
            case TEMPORARY -> retry(id, attempts, failure);
        };
    }

    private DeliveryOutcome retry(UUID id, int attempts, SendFailure failure) {
        Duration retryAfter = failure.retryAfter();

        return retryAfter != null
                ? new DeliveryOutcome.Retry(id, failure.code(), retryAfter, false)
                : new DeliveryOutcome.Retry(
                        id, failure.code(), retryPolicy.backoff(attempts), true);
    }

    private boolean deliveryFeedback(EmailConnection provider) {
        return provider != null
                && providerTypes
                        .find(provider.type())
                        .map(implementation -> implementation.descriptor().deliveryFeedback())
                        .orElse(false);
    }
}
