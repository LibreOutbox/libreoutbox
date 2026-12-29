// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.ResultActions;

class SequenceRuntimeIntegrationTest extends SequenceTestBase {
    @Test
    void given_welcomeFlow_when_eventAndDelayElapse_then_sendsWaitsAndBranches() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        consoleProvider(owner);
        publishedTemplate(owner, "welcome");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "onboarding",
                        definition(
                                eventTrigger("user.signed_up"),
                                "ONCE",
                                steps(
                                        "welcome",
                                        Map.of(
                                                "type", "SEND_EMAIL",
                                                "template", "welcome",
                                                "next", "wait"),
                                        "wait",
                                        Map.of("type", "DELAY", "duration", "P2D", "next", "check"),
                                        "check",
                                        Map.of(
                                                "type", "CONDITION",
                                                "condition",
                                                        Map.of(
                                                                "path", "contact.attributes.plan",
                                                                "op", "eq",
                                                                "value", "pro"),
                                                "yes", "end",
                                                "no", "nudge"),
                                        "nudge",
                                        Map.of("type", "EXIT", "reason", "not-pro"),
                                        "end",
                                        Map.of("type", "EXIT", "reason", "pro"))));
        UUID pro = contact(owner, "pro@example.com", Map.of("plan", "pro"));

        // WHEN
        track(owner, "user.signed_up", pro, null);
        runDue();

        // THEN
        Map<String, Object> waiting = onlyRun(owner, sequenceId);
        assertThat(waiting.get("status")).isEqualTo("ACTIVE");
        assertThat(waiting.get("currentStep")).isEqualTo("wait");
        assertThat(outcomes(waiting)).containsExactly("welcome:SENT", "wait:DELAYED");
        mvc.perform(owner.get("/api/v1/messages?contactId={id}", pro))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].status").value("QUEUED"));
        advance(Duration.ofDays(1));
        assertThat(onlyRun(owner, sequenceId).get("status")).isEqualTo("ACTIVE");
        advance(Duration.ofDays(1).plusMinutes(1));
        Map<String, Object> ended = onlyRun(owner, sequenceId);
        assertThat(ended.get("status")).isEqualTo("EXITED");
        assertThat(ended.get("exitReason")).isEqualTo("pro");
        assertThat(runs(owner, sequenceId).getFirst().get("contactEmail"))
                .isEqualTo("pro@example.com");
        assertThat(outcomes(ended))
                .containsExactly(
                        "welcome:SENT", "wait:DELAYED", "wait:ELAPSED", "check:YES", "end:EXITED");
        track(owner, "user.signed_up", pro, null);
        assertThat(runs(owner, sequenceId)).hasSize(1);
        mvc.perform(owner.get("/api/v1/sequences/{id}/stats", sequenceId))
                .andExpect(jsonPath("$.totalRuns").value(1))
                .andExpect(jsonPath("$.runs.EXITED").value(1))
                .andExpect(jsonPath("$.steps[0].step").value("check"))
                .andExpect(jsonPath("$.steps[0].outcomes.YES").value(1));
        mvc.perform(owner.get("/api/v1/contacts/{id}/activity", pro))
                .andExpect(
                        jsonPath("$.items[?(@.type == 'sequence_run')].title").value("onboarding"));
    }

    @Test
    void given_triggerCondition_when_events_then_onlyMatchingContactsStartAndFilteredMayEnterLater()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> trigger =
                Map.of(
                        "type",
                        "EVENT",
                        "event",
                        "order.placed",
                        "condition",
                        Map.of(
                                "all",
                                List.of(
                                        Map.of(
                                                "path", "contact.subscribed",
                                                "op", "eq",
                                                "value", true),
                                        Map.of(
                                                "path", "event.data.orderId",
                                                "op", "eq",
                                                "value", "A-7"))));
        UUID sequenceId =
                activeSequence(
                        owner,
                        "consented",
                        definition(
                                trigger,
                                "ONCE",
                                steps("end", Map.of("type", "EXIT", "reason", "done"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        subscribe(owner, ada, false);
        track(owner, "order.placed", ada, null);
        runDue();
        assertThat(runs(owner, sequenceId)).isEmpty();
        subscribe(owner, ada, true);

        // WHEN
        track(owner, "order.placed", ada, null);
        runDue();

        // THEN
        assertThat(onlyRun(owner, sequenceId).get("exitReason")).isEqualTo("done");
        mvc.perform(owner.get("/api/v1/sequences/{id}", sequenceId))
                .andExpect(jsonPath("$.definition.trigger.condition.all", hasSize(2)));
    }

    private void subscribe(Api.Session owner, UUID contactId, boolean subscribed) throws Exception {
        mvc.perform(
                        owner.patch("/api/v1/contacts/{id}", contactId)
                                .content(Bodies.json("subscribed", subscribed)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({"order-7, true, RECEIVED", "order-8, false, TIMED_OUT"})
    void given_waitWithCorrelation_when_eventOrTimeout_then_matchingBranch(
            String correlationKey, boolean received, String outcome) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "orders",
                        definition(
                                eventTrigger("order.placed"),
                                "CONCURRENT",
                                steps(
                                        "wait",
                                        Map.of(
                                                "type", "WAIT_FOR_EVENT",
                                                "event", "order.paid",
                                                "timeout", "PT1H",
                                                "received", "paid",
                                                "timedOut", "unpaid"),
                                        "paid",
                                        Map.of("type", "EXIT", "reason", "paid"),
                                        "unpaid",
                                        Map.of("type", "EXIT", "reason", "unpaid"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "order.placed", ada, "order-7");
        runDue();
        assertThat(onlyRun(owner, sequenceId).get("status")).isEqualTo("WAITING");

        // WHEN
        track(owner, "order.paid", ada, correlationKey);
        runDue();
        advance(received ? Duration.ZERO : Duration.ofHours(2));

        // THEN
        Map<String, Object> run = onlyRun(owner, sequenceId);
        assertThat(run.get("status")).isEqualTo("EXITED");
        assertThat(run.get("exitReason")).isEqualTo(received ? "paid" : "unpaid");
        assertThat(outcomes(run))
                .containsExactly(
                        "wait:WAITING",
                        "wait:" + outcome,
                        (received ? "paid" : "unpaid") + ":EXITED");
    }

    @Test
    void given_updateContactStep_when_run_then_attributesAndSubscriptionChange() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "upgrade",
                        definition(
                                eventTrigger("plan.upgraded"),
                                "ONCE",
                                steps(
                                        "mark",
                                        Map.of(
                                                "type",
                                                "UPDATE_CONTACT",
                                                "attributes",
                                                Map.of("upgraded", true),
                                                "subscribed",
                                                false))));
        UUID ada = contact(owner, "ada@example.com", Map.of("plan", "free"));

        // WHEN
        track(owner, "plan.upgraded", ada, null);
        runDue();

        // THEN
        Map<String, Object> run = onlyRun(owner, sequenceId);
        assertThat(run.get("status")).isEqualTo("COMPLETED");
        assertThat(outcomes(run)).containsExactly("mark:UPDATED");
        mvc.perform(owner.get("/api/v1/contacts/{id}", ada))
                .andExpect(jsonPath("$.attributes.upgraded").value(true))
                .andExpect(jsonPath("$.attributes.plan").value("free"))
                .andExpect(jsonPath("$.subscribed").value(false));
    }

    @ParameterizedTest
    @CsvSource({"ONCE, 1", "AFTER_COMPLETION, 1", "CONCURRENT, 4"})
    void given_reentryPolicy_when_concurrentEvents_then_enrolledAccordingly(
            String reentry, int expectedRuns) throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "visits",
                        definition(
                                eventTrigger("page.visited"),
                                reentry,
                                steps("wait", Map.of("type", "DELAY", "duration", "PT1H"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        ExecutorService executor = Executors.newFixedThreadPool(4);
        List<Callable<Void>> tasks = new ArrayList<>();

        for (int index = 0; index < 4; index++) {
            tasks.add(() -> {
                track(owner, "page.visited", ada, null);

                return null;
            });
        }

        // WHEN
        try {
            for (Future<Void> future : executor.invokeAll(tasks)) {
                future.get();
            }
        } finally {
            executor.shutdown();
        }

        // THEN
        assertThat(runs(owner, sequenceId)).hasSize(expectedRuns);
    }

    @Test
    void given_scheduleWithAudience_when_fireTimePasses_then_eligibleMembersEnrolledOnce()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID audience =
                Bodies.id(
                        mvc.perform(
                                        owner.post("/api/v1/audiences")
                                                .content(
                                                        Bodies.json(
                                                                "key", "pros",
                                                                "name", "Pros",
                                                                "definition",
                                                                        Map.of(
                                                                                "path",
                                                                                "contact.attributes.plan",
                                                                                "op",
                                                                                "eq",
                                                                                "value",
                                                                                "pro"))))
                                .andExpect(status().isCreated()));
        contact(owner, "pro1@example.com", Map.of("plan", "pro"));
        contact(owner, "pro2@example.com", Map.of("plan", "pro"));
        contact(owner, "free@example.com", Map.of("plan", "free"));
        UUID sequenceId =
                activeSequence(
                        owner,
                        "digest",
                        definition(
                                Map.of(
                                        "type", "SCHEDULE",
                                        "cron", "0 0 * * * *",
                                        "timezone", "Europe/Sofia",
                                        "audienceId", audience.toString()),
                                "ONCE",
                                steps("done", Map.of("type", "EXIT"))));
        runDue();
        assertThat(runs(owner, sequenceId)).isEmpty();

        // WHEN
        advance(Duration.ofMinutes(61));
        advance(Duration.ofMinutes(61));

        // THEN
        List<Map<String, Object>> runs = runs(owner, sequenceId);
        assertThat(runs).hasSize(2).allMatch(run -> "EXITED".equals(run.get("status")));
        mvc.perform(owner.get("/api/v1/sequences/{id}", sequenceId))
                .andExpect(jsonPath("$.nextScheduledAt").isNotEmpty());
    }

    @Test
    void given_loopWithDelay_when_stepLimitReached_then_runFails() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "loop",
                        definition(
                                eventTrigger("loop.start"),
                                "ONCE",
                                steps(
                                        "tick",
                                        Map.of(
                                                "type",
                                                "DELAY",
                                                "duration",
                                                "PT1M",
                                                "next",
                                                "tick"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "loop.start", ada, null);

        // WHEN
        for (int minute = 0; minute < 15; minute++) {
            advance(Duration.ofMinutes(2));
        }

        // THEN
        Map<String, Object> run = onlyRun(owner, sequenceId);
        assertThat(run.get("status")).isEqualTo("FAILED");
        assertThat(run.get("exitReason")).isEqualTo("step-limit");
    }

    @Test
    void given_maxLifetime_when_delayOutlivesIt_then_runExpiresOnTime() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Map<String, Object> definition =
                definition(
                        eventTrigger("trial.started"),
                        "ONCE",
                        steps("wait", Map.of("type", "DELAY", "duration", "P10D")));
        definition.put("maxLifetime", "PT1H");
        UUID sequenceId = activeSequence(owner, "trial", definition);
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "trial.started", ada, null);
        runDue();

        // WHEN
        advance(Duration.ofMinutes(61));

        // THEN
        Map<String, Object> run = onlyRun(owner, sequenceId);
        assertThat(run.get("status")).isEqualTo("EXPIRED");
        assertThat(run.get("exitReason")).isEqualTo("max-lifetime");
    }

    @Test
    void given_pausedOrArchivedSequence_when_events_then_noEnrolmentAndRunsCancelled()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "visits",
                        definition(
                                eventTrigger("page.visited"),
                                "CONCURRENT",
                                steps("wait", Map.of("type", "DELAY", "duration", "P1D"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "page.visited", ada, null);
        mvc.perform(owner.post("/api/v1/sequences/{id}/pause", sequenceId))
                .andExpect(status().isOk());

        // WHEN
        track(owner, "page.visited", ada, null);
        mvc.perform(owner.delete("/api/v1/sequences/{id}", sequenceId))
                .andExpect(status().isNoContent());

        // THEN
        List<Map<String, Object>> runs = runs(owner, sequenceId);
        assertThat(runs).hasSize(1);
        assertThat(runs.getFirst().get("status")).isEqualTo("CANCELLED");
        assertThat(runs.getFirst().get("exitReason")).isEqualTo("sequence-archived");
    }

    @Test
    void given_manualSequence_when_startAndCancel_then_runLifecycle() throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "manual",
                        definition(
                                Map.of("type", "MANUAL"),
                                "AFTER_COMPLETION",
                                steps(
                                        "check",
                                        Map.of(
                                                "type", "CONDITION",
                                                "condition",
                                                        Map.of(
                                                                "path",
                                                                "run.data.vip",
                                                                "op",
                                                                "eq",
                                                                "value",
                                                                true),
                                                "yes", "wait"),
                                        "wait",
                                        Map.of("type", "DELAY", "duration", "P1D"))));
        UUID eventSequence =
                activeSequence(
                        owner,
                        "event",
                        definition(
                                eventTrigger("x"), "ONCE", steps("done", Map.of("type", "EXIT"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        String body =
                Bodies.json(
                        "contact", Map.of("email", "ada@example.com"), "data", Map.of("vip", true));

        // WHEN
        ResultActions started =
                mvc.perform(owner.post("/api/v1/sequences/{id}/runs", sequenceId).content(body));

        // THEN
        String runId =
                Bodies.read(
                                started.andExpect(status().isCreated())
                                        .andExpect(jsonPath("$.contactId").value(ada.toString()))
                                        .andExpect(jsonPath("$.version").value(1)))
                        .get("id")
                        .toString();
        runDue();
        assertThat(outcomes(run(owner, runId))).containsExactly("check:YES", "wait:DELAYED");
        mvc.perform(owner.post("/api/v1/sequences/{id}/runs", sequenceId).content(body))
                .andExpect(status().isConflict());
        mvc.perform(owner.post("/api/v1/sequences/{id}/runs", eventSequence).content(body))
                .andExpect(status().isConflict());
        mvc.perform(
                        owner.post("/api/v1/sequences/{id}/runs", sequenceId)
                                .content(
                                        Bodies.json(
                                                "contact", Map.of("email", "nobody@example.com"))))
                .andExpect(status().isNotFound());
        mvc.perform(owner.post("/api/v1/sequence-runs/{id}/cancel", runId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(owner.post("/api/v1/sequence-runs/{id}/cancel", runId))
                .andExpect(status().isConflict());
        mvc.perform(owner.get("/api/v1/sequences/{id}/runs?status=CANCELLED", sequenceId))
                .andExpect(jsonPath("$.items", hasSize(1)));
        Api.Session viewer = people.join(owner, "viewer@example.com", "VIEWER");
        mvc.perform(viewer.post("/api/v1/sequence-runs/{id}/cancel", runId))
                .andExpect(status().isForbidden());
        UUID other =
                Bodies.id(
                        mvc.perform(
                                        owner.post("/api/v1/workspaces")
                                                .content(Bodies.json("name", "Other")))
                                .andExpect(status().isCreated()));
        mvc.perform(owner.inWorkspace(other).get("/api/v1/sequence-runs/{id}", runId))
                .andExpect(status().isNotFound());
    }

    @Test
    void given_contactWithRuns_when_contactDeleted_then_runsCancelledAndAnonymized()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "visits",
                        definition(
                                eventTrigger("page.visited"),
                                "ONCE",
                                steps("wait", Map.of("type", "DELAY", "duration", "P1D"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "page.visited", ada, null);
        runDue();

        // WHEN
        mvc.perform(owner.delete("/api/v1/contacts/{id}", ada)).andExpect(status().isNoContent());

        // THEN
        Map<String, Object> run = onlyRun(owner, sequenceId);
        assertThat(run.get("status")).isEqualTo("CANCELLED");
        assertThat(run.get("exitReason")).isEqualTo("contact-deleted");
        assertThat(run.get("contactId")).isNull();
    }
}
