// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.messaging.model.EnqueueCommand;
import com.libreoutbox.messaging.model.EnqueueResult;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.MessageRejectedException;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.service.MessageService;
import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code SEND_EMAIL}: queues the template for the contact. {@code {{data.*}}} is the event data
 * overlaid with the run data, and {@code {{event.*}}} the run's event. The message is queued in its
 * own transaction (a rendering failure must not roll the run back) with an idempotency key of the
 * step execution, so a retried execution returns the original message instead of sending twice.
 */
@Component
public class SendEmailStep implements StepExecutor {
    private final MessageService messages;
    private final TransactionTemplate newTransaction;

    public SendEmailStep(MessageService messages, PlatformTransactionManager transactionManager) {
        this.messages = messages;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public StepType type() {
        return StepType.SEND_EMAIL;
    }

    @Override
    public StepResult execute(StepContext context) {
        EnqueueCommand command =
                EnqueueCommand.builder()
                        .workspaceId(context.workspaceId())
                        .contactId(context.contact().id())
                        .templateKey(context.step().template())
                        .data(templateData(context))
                        .variables(Map.of("event", context.event()))
                        .origin(MessageOrigin.SEQUENCE)
                        .originRef(context.runId().toString())
                        .idempotencyKey(context.executionKey())
                        .build();

        try {
            EnqueueResult result = newTransaction.execute(status -> messages.enqueue(command));
            String detail = "message " + result.messageId();

            if (result.status() == MessageStatus.SUPPRESSED) {
                return new StepResult.Advance(
                        StepOutcome.SUPPRESSED, context.step().suppressed(), detail);
            }

            return new StepResult.Advance(StepOutcome.SENT, context.step().next(), detail);
        } catch (MessageRejectedException exception) {
            return new StepResult.Advance(
                    StepOutcome.FAILED, context.step().failed(), exception.reason().name());
        }
    }

    static Map<String, Object> templateData(StepContext context) {
        Map<String, Object> data = new LinkedHashMap<>();

        if (context.event().get("data") instanceof Map<?, ?> eventData) {
            eventData.forEach((key, value) -> data.put(String.valueOf(key), value));
        }

        data.putAll(context.runData());

        return data;
    }
}
