// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.sequences.engine.WebhookStepWorker;
import com.libreoutbox.sequences.service.SequenceScheduleJob;
import com.libreoutbox.support.Api;
import com.libreoutbox.support.Bodies;
import com.libreoutbox.support.IntegrationTest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.flowable.engine.ManagementService;
import org.flowable.job.api.Job;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

/** Shared fixtures of the sequence integration tests: a movable clock, templates and sequences. */
@Import(SequenceTestBase.ClockConfiguration.class)
@TestPropertySource(properties = "libreoutbox.sequences.max-steps-per-run=10")
abstract class SequenceTestBase extends IntegrationTest {
    @Autowired protected MutableClock clock;
    @Autowired protected WebhookStepWorker webhooks;
    @Autowired protected ManagementService engineManagement;
    @Autowired protected SequenceScheduleJob schedules;

    @BeforeEach
    void resetClock() {
        clock.reset();
    }

    /**
     * Fires due schedules, then plays the worker nodes until nothing is due: moves due timers to
     * the executable jobs, executes the engine's jobs and the pending webhook calls (the job
     * executor itself is switched off in tests so every step is deterministic).
     */
    protected void runDue() {
        schedules.fireDue();

        for (int round = 0; round < 500 && executeDue(); round++) {
            // keep going
        }
    }

    private boolean executeDue() {
        boolean progressed = false;

        for (Job timer : engineManagement.createTimerJobQuery().executable().list()) {
            engineManagement.moveTimerToExecutableJob(timer.getId());
            progressed = true;
        }

        for (Job job : engineManagement.createJobQuery().list()) {
            engineManagement.executeJob(job.getId());
            progressed = true;
        }

        return webhooks.processOnce() > 0 || progressed;
    }

    protected void advance(Duration duration) {
        clock.advance(duration);
        runDue();
    }

    protected void consoleProvider(Api.Session owner) throws Exception {
        mvc.perform(
                        owner.post("/api/v1/providers")
                                .content(
                                        Bodies.json(
                                                "name",
                                                "Dev",
                                                "type",
                                                "CONSOLE",
                                                "fromEmail",
                                                "dev@example.com")))
                .andExpect(status().isCreated());
    }

    protected void publishedTemplate(Api.Session owner, String key) throws Exception {
        String id =
                Bodies.read(
                                mvc.perform(
                                                owner.post("/api/v1/templates")
                                                        .content(
                                                                Bodies.json(
                                                                        "key",
                                                                        key,
                                                                        "name",
                                                                        key,
                                                                        "category",
                                                                        "TRANSACTIONAL",
                                                                        "subject",
                                                                        "Hello",
                                                                        "html",
                                                                        "<p>Hi {{default data.orderId \"\"}}</p>")))
                                        .andExpect(status().isCreated()))
                        .get("id")
                        .toString();
        mvc.perform(owner.post("/api/v1/templates/{id}/publish", id)).andExpect(status().isOk());
    }

    protected UUID contact(Api.Session owner, String email, Map<String, Object> attributes)
            throws Exception {
        return Bodies.id(
                mvc.perform(
                                owner.post("/api/v1/contacts")
                                        .content(
                                                Bodies.json(
                                                        "email",
                                                        email,
                                                        "subscribed",
                                                        true,
                                                        "attributes",
                                                        attributes)))
                        .andExpect(status().isCreated()));
    }

    protected ResultActions createSequence(
            Api.Session session, String key, Map<String, Object> definition) throws Exception {
        return mvc.perform(
                session.post("/api/v1/sequences")
                        .content(
                                Bodies.json(
                                        "key",
                                        key,
                                        "name",
                                        "Sequence " + key,
                                        "definition",
                                        definition)));
    }

    /** Creates and publishes a sequence; returns its id. */
    protected UUID activeSequence(Api.Session owner, String key, Map<String, Object> definition)
            throws Exception {
        UUID id = Bodies.id(createSequence(owner, key, definition).andExpect(status().isCreated()));
        mvc.perform(owner.post("/api/v1/sequences/{id}/publish", id)).andExpect(status().isOk());

        return id;
    }

    protected void track(Api.Session session, String name, UUID contactId, String correlationKey)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("contact", Map.of("id", contactId));
        body.put("data", Map.of("orderId", "A-7"));

        if (correlationKey != null) {
            body.put("correlationKey", correlationKey);
        }

        mvc.perform(session.post("/api/v1/events").content(Json.write(body)))
                .andExpect(status().isAccepted());
    }

    @SuppressWarnings("unchecked")
    protected List<Map<String, Object>> runs(Api.Session session, UUID sequenceId)
            throws Exception {
        return (List<Map<String, Object>>)
                Bodies.read(
                                mvc.perform(session.get("/api/v1/sequences/{id}/runs", sequenceId))
                                        .andExpect(status().isOk()))
                        .get("items");
    }

    protected Map<String, Object> run(Api.Session session, Object runId) throws Exception {
        return Bodies.read(
                mvc.perform(session.get("/api/v1/sequence-runs/{id}", runId))
                        .andExpect(status().isOk()));
    }

    /** The only run of the sequence. */
    protected Map<String, Object> onlyRun(Api.Session session, UUID sequenceId) throws Exception {
        List<Map<String, Object>> runs = runs(session, sequenceId);

        if (runs.size() != 1) {
            throw new AssertionError("Expected one run but found " + runs.size());
        }

        return run(session, runs.getFirst().get("id"));
    }

    @SuppressWarnings("unchecked")
    protected static List<String> outcomes(Map<String, Object> run) {
        return ((List<Map<String, Object>>) run.get("steps"))
                .stream().map(step -> step.get("step") + ":" + step.get("outcome")).toList();
    }

    protected static Map<String, Object> eventTrigger(String event) {
        return Map.of("type", "EVENT", "event", event);
    }

    protected static Map<String, Object> definition(
            Map<String, Object> trigger, String reentry, Map<String, Object> steps) {
        Map<String, Object> definition = new LinkedHashMap<>();
        definition.put("trigger", trigger);
        definition.put("start", steps.keySet().iterator().next());
        definition.put("reentry", reentry);
        definition.put("steps", steps);

        return definition;
    }

    /** Ordered steps from alternating keys and step maps. */
    protected static Map<String, Object> steps(Object... keysAndSteps) {
        return Bodies.map(keysAndSteps);
    }

    /** A clock tests can move forward; starts at the real time. */
    static final class MutableClock extends Clock {
        private final AtomicReference<Duration> offset = new AtomicReference<>(Duration.ZERO);

        void advance(Duration duration) {
            offset.updateAndGet(current -> current.plus(duration));
        }

        void reset() {
            offset.set(Duration.ZERO);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.now().plus(offset.get());
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {
        @Bean
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }
}
