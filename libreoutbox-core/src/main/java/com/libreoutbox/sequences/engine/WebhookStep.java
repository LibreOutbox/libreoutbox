// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;
import com.libreoutbox.webhooks.model.WebhookResult;
import com.libreoutbox.webhooks.service.WebhookDispatcher;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@code WEBHOOK}: calls the workspace's webhook endpoint through the controlled HTTP executor with
 * {@code {sequence: {id, key}, run: {id}, contact: {id, email}, event}}. The call is made by the
 * webhook worker, never inside a database transaction. Retryable failures are retried {@value
 * #MAX_RETRIES} times with growing delays by the engine's retry timer (the delivery id stays the
 * same so receivers can deduplicate), then the step continues with {@code failed}.
 */
@Component
@RequiredArgsConstructor
public class WebhookStep implements StepExecutor {
    static final int MAX_RETRIES = 3;
    static final List<Duration> BACKOFF =
            List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15));

    private static final String DEFAULT_METHOD = "POST";

    private final WebhookDispatcher dispatcher;

    @Override
    public StepType type() {
        return StepType.WEBHOOK;
    }

    /** Calls the endpoint over the network, so it runs outside of any database transaction. */
    @Override
    public boolean external() {
        return true;
    }

    @Override
    public StepResult execute(StepContext context) {
        String method = context.step().method() == null ? DEFAULT_METHOD : context.step().method();
        UUID deliveryId =
                UUID.nameUUIDFromBytes(context.executionKey().getBytes(StandardCharsets.UTF_8));
        WebhookResult result =
                dispatcher.deliver(
                        context.workspaceId(),
                        context.step().webhook(),
                        method,
                        payload(context),
                        deliveryId);

        if (result.succeeded()) {
            return new StepResult.Advance(
                    StepOutcome.DELIVERED, context.step().next(), "HTTP " + result.statusCode());
        }

        String detail = describe(result);

        if (result.retryable() && context.attempt() < MAX_RETRIES) {
            Instant wakeAt = context.now().plus(BACKOFF.get(context.attempt()));

            return new StepResult.Retry(wakeAt, detail);
        }

        return new StepResult.Advance(StepOutcome.FAILED, context.step().failed(), detail);
    }

    static Map<String, Object> payload(StepContext context) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sequence", Map.of("id", context.sequenceId(), "key", context.sequenceKey()));
        payload.put("run", Map.of("id", context.runId()));
        payload.put(
                "contact",
                Map.of("id", context.contact().id(), "email", context.contact().email()));
        payload.put("event", context.event());

        return payload;
    }

    private static String describe(WebhookResult result) {
        return result.statusCode() > 0
                ? result.errorCode() + " (HTTP " + result.statusCode() + ")"
                : result.errorCode();
    }
}
