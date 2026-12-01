// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.model.ContactSnapshot;
import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.model.EnqueueCommand;
import com.libreoutbox.messaging.model.EnqueueResult;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.MessageRejectedException;
import com.libreoutbox.messaging.model.MessageStatus;
import com.libreoutbox.messaging.service.MessageService;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepDefinition;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;
import com.libreoutbox.webhooks.model.WebhookResult;
import com.libreoutbox.webhooks.service.WebhookDispatcher;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

class StepExecutorsTest {
    private static final Instant NOW = Instant.parse("2026-11-28T10:00:00Z");
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final ContactSnapshot CONTACT =
            new ContactSnapshot(
                    UUID.randomUUID(),
                    WORKSPACE,
                    "ada@example.com",
                    null,
                    true,
                    ContactStatus.ACTIVE,
                    Map.of("plan", "pro"),
                    NOW,
                    NOW);

    private static StepDefinition step(
            StepType type, String template, String duration, String event, String timeout) {
        return new StepDefinition(
                type,
                template,
                "next",
                "failed",
                "suppressed",
                duration,
                event,
                timeout,
                "received",
                "timedOut",
                Map.of("path", "contact.attributes.plan", "op", "eq", "value", "pro"),
                "yes",
                "no",
                "crm",
                null,
                Map.of("x", 1),
                false,
                null);
    }

    private static StepContext context(StepDefinition step, int attempt) {
        return new StepContext(
                WORKSPACE,
                UUID.randomUUID(),
                "flow",
                UUID.randomUUID(),
                "step",
                step,
                3,
                attempt,
                CONTACT,
                Map.of("name", "order.placed", "data", Map.of("orderId", "A-1", "total", 5)),
                Map.of("total", 7),
                NOW);
    }

    private static PlatformTransactionManager transactions() {
        PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));

        return manager;
    }

    @Test
    void given_queuedOrSuppressedMessage_when_sendEmail_then_branchAndIdempotentCommand() {
        // GIVEN
        MessageService messages = mock(MessageService.class);
        UUID messageId = UUID.randomUUID();
        when(messages.enqueue(any()))
                .thenReturn(new EnqueueResult(messageId, MessageStatus.QUEUED, false))
                .thenReturn(new EnqueueResult(messageId, MessageStatus.SUPPRESSED, false));
        SendEmailStep executor = new SendEmailStep(messages, transactions());
        StepContext context = context(step(StepType.SEND_EMAIL, "welcome", null, null, null), 0);

        // WHEN
        StepResult sent = executor.execute(context);
        StepResult suppressed = executor.execute(context);

        // THEN
        assertThat(sent)
                .isEqualTo(
                        new StepResult.Advance(StepOutcome.SENT, "next", "message " + messageId));
        assertThat(suppressed.outcome()).isEqualTo(StepOutcome.SUPPRESSED);
        assertThat(((StepResult.Advance) suppressed).next()).isEqualTo("suppressed");
        ArgumentCaptor<EnqueueCommand> command = ArgumentCaptor.forClass(EnqueueCommand.class);
        verify(messages, times(2)).enqueue(command.capture());
        assertThat(command.getValue().idempotencyKey()).isEqualTo(context.executionKey());
        assertThat(command.getValue().origin()).isEqualTo(MessageOrigin.SEQUENCE);
        assertThat(command.getValue().data())
                .containsEntry("orderId", "A-1")
                .containsEntry("total", 7);
    }

    @Test
    void given_rejectedMessage_when_sendEmail_then_failedBranch() {
        // GIVEN
        MessageService messages = mock(MessageService.class);
        when(messages.enqueue(any()))
                .thenThrow(
                        new MessageRejectedException(
                                MessageRejectedException.Reason.TEMPLATE_UNAVAILABLE, "gone"));
        SendEmailStep executor = new SendEmailStep(messages, transactions());

        // WHEN
        StepResult result =
                executor.execute(context(step(StepType.SEND_EMAIL, "x", null, null, null), 0));

        // THEN
        assertThat(result)
                .isEqualTo(
                        new StepResult.Advance(
                                StepOutcome.FAILED, "failed", "TEMPLATE_UNAVAILABLE"));
    }

    @Test
    void given_delayAndWait_when_executeAndResume_then_sleepWaitAndBranches() {
        // GIVEN
        DelayStep delay = new DelayStep();
        WaitForEventStep wait = new WaitForEventStep();
        StepContext delayContext = context(step(StepType.DELAY, null, "PT2H", null, null), 0);
        StepContext waitContext =
                context(step(StepType.WAIT_FOR_EVENT, null, null, "order.paid", "P1D"), 0);

        // WHEN
        StepResult sleep = delay.execute(delayContext);
        StepResult waiting = wait.execute(waitContext);

        // THEN
        assertThat(sleep)
                .isEqualTo(
                        new StepResult.Sleep(
                                StepOutcome.DELAYED,
                                NOW.plusSeconds(7200),
                                StepOutcome.ELAPSED,
                                "until " + NOW.plusSeconds(7200)));
        assertThat(delay.resume(delayContext, StepOutcome.ELAPSED))
                .isEqualTo(new StepResult.Advance(StepOutcome.ELAPSED, "next", null));
        assertThat(waiting)
                .isEqualTo(
                        new StepResult.Wait(
                                "order.paid",
                                NOW.plusSeconds(86_400),
                                "until " + NOW.plusSeconds(86_400)));
        assertThat(wait.resume(waitContext, StepOutcome.RECEIVED))
                .isEqualTo(new StepResult.Advance(StepOutcome.RECEIVED, "received", null));
        assertThat(wait.resume(waitContext, StepOutcome.TIMED_OUT))
                .isEqualTo(new StepResult.Advance(StepOutcome.TIMED_OUT, "timedOut", null));
        assertThatThrownBy(() -> delay.resume(delayContext, StepOutcome.RECEIVED))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> wait.resume(waitContext, StepOutcome.ELAPSED))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @CsvSource({"pro, YES, yes", "free, NO, no"})
    void given_contactAttributes_when_condition_then_matchingBranch(
            String plan, StepOutcome outcome, String branch) {
        // GIVEN
        ContactService contacts = mock(ContactService.class);
        when(contacts.variables(CONTACT)).thenReturn(Map.of("attributes", Map.of("plan", plan)));
        ConditionStep executor = new ConditionStep(contacts);

        // WHEN
        StepResult result =
                executor.execute(context(step(StepType.CONDITION, null, null, null, null), 0));

        // THEN
        assertThat(result).isEqualTo(new StepResult.Advance(outcome, branch, null));
    }

    @Test
    void given_webhookResults_when_execute_then_deliveredRetriedOrFailed() {
        // GIVEN
        WebhookDispatcher dispatcher = mock(WebhookDispatcher.class);
        when(dispatcher.deliver(eq(WORKSPACE), eq("crm"), eq("POST"), any(), any()))
                .thenReturn(WebhookResult.success(200))
                .thenReturn(WebhookResult.failure(503, true, "WEBHOOK_SERVER_ERROR"))
                .thenReturn(WebhookResult.failure(503, true, "WEBHOOK_SERVER_ERROR"))
                .thenReturn(WebhookResult.failure(0, false, "WEBHOOK_ENDPOINT_NOT_FOUND"));
        WebhookStep executor = new WebhookStep(dispatcher);
        StepDefinition step = step(StepType.WEBHOOK, null, null, null, null);

        // WHEN
        List<StepResult> results =
                List.of(
                        executor.execute(context(step, 0)),
                        executor.execute(context(step, 1)),
                        executor.execute(context(step, WebhookStep.MAX_RETRIES)),
                        executor.execute(context(step, 0)));

        // THEN
        assertThat(results.get(0))
                .isEqualTo(new StepResult.Advance(StepOutcome.DELIVERED, "next", "HTTP 200"));
        assertThat(results.get(1))
                .isEqualTo(
                        new StepResult.Retry(
                                NOW.plus(WebhookStep.BACKOFF.get(1)),
                                "WEBHOOK_SERVER_ERROR (HTTP 503)"));
        assertThat(results.get(2))
                .isEqualTo(
                        new StepResult.Advance(
                                StepOutcome.FAILED, "failed", "WEBHOOK_SERVER_ERROR (HTTP 503)"));
        assertThat(results.get(3))
                .isEqualTo(
                        new StepResult.Advance(
                                StepOutcome.FAILED, "failed", "WEBHOOK_ENDPOINT_NOT_FOUND"));
        assertThat(WebhookStep.payload(context(step, 0)))
                .containsKeys("sequence", "run", "contact", "event");
        verify(dispatcher, atLeastOnce())
                .deliver(eq(WORKSPACE), anyString(), anyString(), any(), any(UUID.class));
    }

    @Test
    void given_updateAcceptedOrRejected_when_updateContact_then_updatedOrRunFails() {
        // GIVEN
        ContactService contacts = mock(ContactService.class);
        when(contacts.applyUpdate(any(), any(), any(), any()))
                .thenReturn(CONTACT)
                .thenThrow(ApiException.invalidField("attributes", "INVALID", "too large"));
        UpdateContactStep executor = new UpdateContactStep(contacts, transactions());
        StepContext context = context(step(StepType.UPDATE_CONTACT, null, null, null, null), 0);

        // WHEN
        StepResult updated = executor.execute(context);
        StepResult rejected = executor.execute(context);

        // THEN
        assertThat(updated).isEqualTo(new StepResult.Advance(StepOutcome.UPDATED, "next", null));
        assertThat(rejected)
                .isEqualTo(
                        new StepResult.End(
                                RunStatus.FAILED,
                                StepOutcome.FAILED,
                                UpdateContactStep.REASON,
                                "VALIDATION_FAILED"));
        verify(contacts, times(2)).applyUpdate(WORKSPACE, CONTACT.id(), Map.of("x", 1), false);
    }

    @Test
    void given_exitStep_when_execute_then_endsWithReasonOrDefault() {
        // GIVEN
        ExitStep executor = new ExitStep();
        StepDefinition withReason =
                new StepDefinition(
                        StepType.EXIT,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "done");
        StepDefinition withoutReason =
                new StepDefinition(
                        StepType.EXIT,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null);

        // WHEN
        StepResult result = executor.execute(context(withReason, 0));

        // THEN
        assertThat(result)
                .isEqualTo(new StepResult.End(RunStatus.EXITED, StepOutcome.EXITED, "done", null));
        assertThat(((StepResult.End) executor.execute(context(withoutReason, 0))).reason())
                .isEqualTo(ExitStep.DEFAULT_REASON);
    }

    @Test
    void given_executorSets_when_registry_then_completeAndUniqueRequired() {
        // GIVEN
        List<StepExecutor> all =
                List.of(
                        new DelayStep(),
                        new WaitForEventStep(),
                        new ExitStep(),
                        new ConditionStep(mock(ContactService.class)),
                        new WebhookStep(mock(WebhookDispatcher.class)),
                        new SendEmailStep(mock(MessageService.class), transactions()),
                        new UpdateContactStep(mock(ContactService.class), transactions()));

        // WHEN
        StepExecutors executors = new StepExecutors(all);

        // THEN
        assertThat(executors.of(StepType.EXIT)).isInstanceOf(ExitStep.class);
        assertThatThrownBy(() -> new StepExecutors(List.of(new ExitStep())))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new StepExecutors(List.of(new ExitStep(), new ExitStep())))
                .isInstanceOf(IllegalStateException.class);
    }
}
