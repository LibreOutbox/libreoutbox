// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.events.entity.IncomingEvent;
import com.libreoutbox.events.repository.IncomingEventRepository;
import com.libreoutbox.sequences.engine.SequenceEngine;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.runtime.ProcessInstance;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/** The engine side of sequences: tenants, version pinning and removal of engine state. */
class SequenceEngineIntegrationTest extends SequenceTestBase {
    @Autowired private RuntimeService runtime;
    @Autowired private RepositoryService repository;
    @Autowired private SequenceEngine engine;
    @Autowired private IncomingEventRepository storedEvents;
    @Autowired private TransactionTemplate transactions;

    @Test
    void given_twoWorkspaces_when_runsStart_then_engineStateIsScopedToEachTenant()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session other = owner.inWorkspace(workspace(owner, "Other"));
        UUID ownSequence = activeSequence(owner, "visits", delayed("PT1H", "done"));
        UUID otherSequence = activeSequence(other, "visits", delayed("PT1H", "done"));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        UUID bob = contact(other, "bob@example.com", Map.of());

        // WHEN
        track(owner, "page.visited", ada, null);
        track(other, "page.visited", bob, null);
        runDue();

        // THEN
        String ownRun = onlyRun(owner, ownSequence).get("id").toString();
        String otherRun = onlyRun(other, otherSequence).get("id").toString();
        assertThat(instanceIds(owner.workspaceId())).containsExactly(ownRun);
        assertThat(instanceIds(other.workspaceId())).containsExactly(otherRun);
        assertThat(
                        repository
                                .createDeploymentQuery()
                                .deploymentTenantId(owner.workspaceId().toString())
                                .count())
                .isEqualTo(1);
        engine.delete(other.workspaceId(), UUID.fromString(ownRun), "cross-workspace");
        mvc.perform(other.post("/api/v1/sequence-runs/{id}/cancel", ownRun))
                .andExpect(status().isNotFound());
        assertThat(instanceIds(owner.workspaceId())).containsExactly(ownRun);
    }

    @Test
    void given_runOnFirstVersion_when_secondVersionPublished_then_runStaysOnItsVersion()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId = activeSequence(owner, "visits", delayed("PT1H", "first"));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "page.visited", ada, null);
        runDue();

        // WHEN
        mvc.perform(
                        owner.patch("/api/v1/sequences/{id}", sequenceId)
                                .content(Bodies.json("definition", delayed("PT1H", "second"))))
                .andExpect(status().isOk());
        mvc.perform(owner.post("/api/v1/sequences/{id}/publish", sequenceId))
                .andExpect(status().isOk());
        track(owner, "page.visited", ada, null);
        runDue();
        advance(Duration.ofHours(2));

        // THEN
        List<Map<String, Object>> runs = runs(owner, sequenceId);
        assertThat(runs).hasSize(2);
        assertThat(runs)
                .extracting(run -> run.get("version") + ":" + run.get("exitReason"))
                .containsExactlyInAnyOrder("1:first", "2:second");
        assertThat(
                        repository
                                .createProcessDefinitionQuery()
                                .processDefinitionTenantId(owner.workspaceId().toString())
                                .count())
                .isEqualTo(2);
    }

    @Test
    void given_openRuns_when_cancelledArchivedOrContactErased_then_processInstancesAreDeleted()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId = activeSequence(owner, "visits", delayed("P1D", "done"));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        UUID bob = contact(owner, "bob@example.com", Map.of());
        UUID eve = contact(owner, "eve@example.com", Map.of());
        track(owner, "page.visited", ada, null);
        track(owner, "page.visited", bob, null);
        track(owner, "page.visited", eve, null);
        runDue();
        assertThat(instanceIds(owner.workspaceId())).hasSize(3);
        String adaRun = runOf(owner, sequenceId, ada);

        // WHEN
        mvc.perform(owner.post("/api/v1/sequence-runs/{id}/cancel", adaRun))
                .andExpect(status().isOk());
        mvc.perform(owner.delete("/api/v1/contacts/{id}", bob)).andExpect(status().isNoContent());

        // THEN
        assertThat(instanceIds(owner.workspaceId())).hasSize(1).doesNotContain(adaRun);
        mvc.perform(owner.delete("/api/v1/sequences/{id}", sequenceId))
                .andExpect(status().isNoContent());
        assertThat(instanceIds(owner.workspaceId())).isEmpty();
        assertThat(runs(owner, sequenceId))
                .extracting(run -> run.get("exitReason"))
                .containsExactlyInAnyOrder("cancelled", "contact-deleted", "sequence-archived");
    }

    @Test
    void given_workspaceWithRuns_when_workspaceDeleted_then_deploymentsAndInstancesAreRemoved()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        Api.Session other = owner.inWorkspace(workspace(owner, "Other"));
        activeSequence(owner, "visits", delayed("P1D", "done"));
        activeSequence(other, "visits", delayed("P1D", "done"));
        track(other, "page.visited", contact(other, "bob@example.com", Map.of()), null);
        track(owner, "page.visited", contact(owner, "ada@example.com", Map.of()), null);
        runDue();

        // WHEN
        mvc.perform(owner.delete("/api/v1/workspaces/{id}", other.workspaceId()))
                .andExpect(status().isNoContent());

        // THEN
        assertThat(instanceIds(other.workspaceId())).isEmpty();
        assertThat(
                        repository
                                .createDeploymentQuery()
                                .deploymentTenantId(other.workspaceId().toString())
                                .count())
                .isZero();
        assertThat(instanceIds(owner.workspaceId())).hasSize(1);
    }

    @Test
    void given_eventForAnotherContact_when_runWaits_then_onlyTheWaitingContactResumes()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "orders",
                        definition(
                                eventTrigger("order.placed"),
                                "ONCE",
                                steps(
                                        "wait",
                                        Map.of(
                                                "type", "WAIT_FOR_EVENT",
                                                "event", "order.paid",
                                                "timeout", "P1D",
                                                "received", "paid"),
                                        "paid",
                                        Map.of("type", "EXIT", "reason", "paid"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        UUID bob = contact(owner, "bob@example.com", Map.of());
        track(owner, "order.placed", ada, null);
        runDue();

        // WHEN
        track(owner, "order.paid", bob, null);
        runDue();

        // THEN
        Map<String, Object> waiting = onlyRun(owner, sequenceId);
        assertThat(waiting.get("status")).isEqualTo("WAITING");
        assertThat(waiting.get("waitingFor")).isEqualTo("order.paid");
        track(owner, "order.paid", ada, null);
        runDue();
        assertThat(onlyRun(owner, sequenceId).get("exitReason")).isEqualTo("paid");
        assertThat(instanceIds(owner.workspaceId())).isEmpty();
    }

    @Test
    void given_paymentBeforeWait_when_twoWaitsRun_then_onlyMatchingUnconsumedPaymentsResume()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "orders",
                        definition(
                                eventTrigger("order.placed"),
                                "ONCE",
                                steps(
                                        "first",
                                                Map.of(
                                                        "type",
                                                        "WAIT_FOR_EVENT",
                                                        "event",
                                                        "order.paid",
                                                        "timeout",
                                                        "P1D",
                                                        "received",
                                                        "second"),
                                        "second",
                                                Map.of(
                                                        "type",
                                                        "WAIT_FOR_EVENT",
                                                        "event",
                                                        "order.paid",
                                                        "timeout",
                                                        "P1D",
                                                        "received",
                                                        "paid"),
                                        "paid", Map.of("type", "EXIT", "reason", "paid"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "order.paid", ada, "one");
        track(owner, "order.placed", ada, "one");
        track(owner, "order.paid", ada, "two");
        track(owner, "order.paid", ada, "one");

        // WHEN
        runDue();

        // THEN
        assertThat(onlyRun(owner, sequenceId).get("currentStep")).isEqualTo("second");
        track(owner, "order.paid", ada, "one");
        runDue();
        assertThat(onlyRun(owner, sequenceId).get("exitReason")).isEqualTo("paid");
    }

    @Test
    void given_contactCreatedTrigger_when_awaitedEventStoredBeforeWaitRegisters_then_runResumes()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "welcome",
                        definition(
                                eventTrigger("contact.created"),
                                "ONCE",
                                steps(
                                        "verify",
                                                Map.of(
                                                        "type",
                                                        "WAIT_FOR_EVENT",
                                                        "event",
                                                        "user.verified",
                                                        "timeout",
                                                        "P1D",
                                                        "received",
                                                        "done"),
                                        "done", Map.of("type", "EXIT", "reason", "verified"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "user.verified", ada, null);

        // WHEN
        runDue();

        // THEN
        assertThat(onlyRun(owner, sequenceId).get("exitReason")).isEqualTo("verified");
    }

    @Test
    void given_eventsBeforeEarlierStep_when_laterWaitRegisters_then_onlyNewEventsResumeIt()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "orders",
                        definition(
                                eventTrigger("order.placed"),
                                "ONCE",
                                steps(
                                        "first",
                                                Map.of(
                                                        "type",
                                                        "WAIT_FOR_EVENT",
                                                        "event",
                                                        "order.paid",
                                                        "timeout",
                                                        "P1D",
                                                        "received",
                                                        "mark"),
                                        "mark",
                                                Map.of(
                                                        "type",
                                                        "UPDATE_CONTACT",
                                                        "attributes",
                                                        Map.of("paid", true),
                                                        "next",
                                                        "second"),
                                        "second",
                                                Map.of(
                                                        "type",
                                                        "WAIT_FOR_EVENT",
                                                        "event",
                                                        "order.paid",
                                                        "timeout",
                                                        "P1D",
                                                        "received",
                                                        "paid"),
                                        "paid", Map.of("type", "EXIT", "reason", "paid"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "order.placed", ada, null);
        track(owner, "order.paid", ada, null);
        track(owner, "order.paid", ada, null);

        // WHEN
        runDue();

        // THEN
        assertThat(onlyRun(owner, sequenceId).get("currentStep")).isEqualTo("second");
        assertThat(onlyRun(owner, sequenceId).get("status")).isEqualTo("WAITING");
        track(owner, "order.paid", ada, null);
        runDue();
        assertThat(onlyRun(owner, sequenceId).get("exitReason")).isEqualTo("paid");
    }

    @Test
    void given_storedEventWithoutLiveMatch_when_waitTimesOut_then_receivedBranchIsTaken()
            throws Exception {
        // GIVEN
        Api.Session owner = api.setup("owner@example.com");
        UUID sequenceId =
                activeSequence(
                        owner,
                        "orders",
                        definition(
                                eventTrigger("order.placed"),
                                "ONCE",
                                steps(
                                        "wait",
                                                Map.of(
                                                        "type",
                                                        "WAIT_FOR_EVENT",
                                                        "event",
                                                        "order.paid",
                                                        "timeout",
                                                        "P1D",
                                                        "received",
                                                        "paid",
                                                        "timedOut",
                                                        "late"),
                                        "paid", Map.of("type", "EXIT", "reason", "paid"),
                                        "late", Map.of("type", "EXIT", "reason", "late"))));
        UUID ada = contact(owner, "ada@example.com", Map.of());
        track(owner, "order.placed", ada, null);
        runDue();
        // Stored without notifying the sequence engine, as if the live match had been missed.
        transactions.executeWithoutResult(status ->
                storedEvents.save(
                        new IncomingEvent(
                                owner.workspaceId(),
                                "missed-payment",
                                "order.paid",
                                ada,
                                null,
                                Map.of(),
                                clock.instant())));

        // WHEN
        advance(Duration.ofDays(1).plusMinutes(1));

        // THEN
        Map<String, Object> run = onlyRun(owner, sequenceId);
        assertThat(run.get("exitReason")).isEqualTo("paid");
        assertThat(outcomes(run)).contains("wait:RECEIVED");
    }

    private List<String> instanceIds(UUID workspaceId) {
        return runtime
                .createProcessInstanceQuery()
                .processInstanceTenantId(workspaceId.toString())
                .list()
                .stream()
                .map(ProcessInstance::getId)
                .toList();
    }

    private String runOf(Api.Session session, UUID sequenceId, UUID contactId) throws Exception {
        return runs(session, sequenceId).stream()
                .filter(run -> contactId.toString().equals(run.get("contactId")))
                .findFirst()
                .orElseThrow()
                .get("id")
                .toString();
    }

    private UUID workspace(Api.Session owner, String name) throws Exception {
        return Bodies.id(
                mvc.perform(owner.post("/api/v1/workspaces").content(Bodies.json("name", name)))
                        .andExpect(status().isCreated()));
    }

    private static Map<String, Object> delayed(String duration, String reason) {
        return definition(
                eventTrigger("page.visited"),
                "CONCURRENT",
                steps(
                        "wait",
                        Map.of("type", "DELAY", "duration", duration, "next", "done"),
                        "done",
                        Map.of("type", "EXIT", "reason", reason)));
    }
}
