// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.sequences.engine.ActivityId.Part;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.StepDefinition;
import com.libreoutbox.sequences.model.StepOutcome;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.flowable.bpmn.model.Activity;
import org.flowable.bpmn.model.BoundaryEvent;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.EndEvent;
import org.flowable.bpmn.model.ErrorEventDefinition;
import org.flowable.bpmn.model.EventDefinition;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.ExternalWorkerServiceTask;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowElementsContainer;
import org.flowable.bpmn.model.ImplementationType;
import org.flowable.bpmn.model.IntermediateCatchEvent;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.ReceiveTask;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.ServiceTask;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.SubProcess;
import org.flowable.bpmn.model.TimerEventDefinition;

/**
 * Compiles a validated sequence definition into a BPMN process, built programmatically.
 *
 * <pre>
 * start → journey (async sub-process) → end
 *           ├─ error boundary (run ended by a step) → ended
 *           └─ timer boundary at expiresAt (maxLifetime) → expire → expired
 * </pre>
 *
 * Inside the journey every step is a service task executed by {@code sequenceStep}, followed by
 * what the step type needs: a timer for {@code DELAY}, a receive task with a timeout boundary for
 * {@code WAIT_FOR_EVENT}, an external worker task (with a retry timer) for {@code WEBHOOK}, and an
 * exclusive gateway on the {@code outcome} variable where a step has several branches. A step whose
 * chosen branch is missing (or that ends the run) ends the run in the read model and throws the
 * {@link ProcessVariables#RUN_ENDED} error, so missing branches need no elements.
 *
 * <p>Security: every expression in the model is a constant written here ({@code ${outcome ==
 * 'YES'}}, {@code ${wakeAt}}, the delegate bean names); step keys only appear in element ids, and
 * durations, predicates and other user input never reach the engine's expression language.
 * Conditions are evaluated by LibreOutbox's predicate evaluator inside the delegate.
 *
 * <p>Performance: the journey is asynchronous, so starting a run only inserts the process instance
 * and one job; the steps then run on worker nodes. Steps are synchronous within a job up to the
 * next wait state (timer, receive task, external task), which keeps the number of job rows per run
 * low; the step after a received event is asynchronous so the event's caller never executes steps.
 */
public final class SequenceCompiler {
    /** The bean executing steps (registered in the engine's restricted bean map). */
    public static final String STEP_DELEGATE = "sequenceStep";

    /** The bean ending expired runs. */
    public static final String EXPIRE_DELEGATE = "sequenceExpire";

    /** The external worker topic of WEBHOOK calls. */
    public static final String WEBHOOK_TOPIC = "libreoutbox-webhook";

    static final String JOURNEY = "journey";

    /** Marks the retry timer of a webhook step as a route target (not a step key: has a dot). */
    private static final String RETRY_TARGET = ".retry";

    private SequenceCompiler() {}

    /** The process definition key of a sequence; every published version is a new version of it. */
    public static String processKey(UUID sequenceId) {
        return "sequence_" + sequenceId.toString().replace("-", "");
    }

    public static BpmnModel compile(UUID sequenceId, String name, SequenceDefinition definition) {
        BpmnModel model = new BpmnModel();
        Process process = new Process();
        process.setId(processKey(sequenceId));
        process.setName(name);
        process.setExecutable(true);
        model.addProcess(process);

        SubProcess journey = new SubProcess();
        journey.setAsynchronous(true);
        add(process, journey, JOURNEY);
        add(process, new StartEvent(), "start");
        add(process, new EndEvent(), "end");
        flow(process, "start", JOURNEY, null);
        flow(process, JOURNEY, "end", null);
        addRunEnded(process, journey);

        if (definition.maxLifetime() != null) {
            addLifetime(process, journey);
        }

        add(journey, new StartEvent(), "entry");
        flow(journey, "entry", ActivityId.of(definition.start(), Part.STEP), null);
        definition.steps().forEach((key, step) -> compileStep(journey, key, step));

        return model;
    }

    private static void addRunEnded(Process process, SubProcess journey) {
        ErrorEventDefinition error = new ErrorEventDefinition();
        error.setErrorCode(ProcessVariables.RUN_ENDED);
        process.addFlowElement(boundary(journey, "runEnded", error));
        add(process, new EndEvent(), "ended");
        flow(process, "runEnded", "ended", null);
    }

    private static void addLifetime(Process process, SubProcess journey) {
        process.addFlowElement(boundary(journey, "lifetime", timer(ProcessVariables.EXPIRES_AT)));
        add(process, serviceTask(EXPIRE_DELEGATE), "expire");
        add(process, new EndEvent(), "expired");
        flow(process, "lifetime", "expire", null);
        flow(process, "expire", "expired", null);
    }

    private static void compileStep(SubProcess journey, String key, StepDefinition step) {
        String id = ActivityId.of(key, Part.STEP);
        add(journey, serviceTask(STEP_DELEGATE), id);

        switch (step.type()) {
            case SEND_EMAIL ->
                    route(
                            journey,
                            key,
                            id,
                            Map.of(
                                    StepOutcome.SENT.name(), nullable(step.next()),
                                    StepOutcome.SUPPRESSED.name(), nullable(step.suppressed()),
                                    StepOutcome.FAILED.name(), nullable(step.failed())));
            case CONDITION ->
                    route(
                            journey,
                            key,
                            id,
                            Map.of(
                                    StepOutcome.YES.name(), nullable(step.yes()),
                                    StepOutcome.NO.name(), nullable(step.no())));
            case DELAY -> compileDelay(journey, key, id, step);
            case WAIT_FOR_EVENT -> compileWait(journey, key, id, step);
            case WEBHOOK -> compileWebhook(journey, key, id, step);
            case UPDATE_CONTACT -> next(journey, id, step.next());
            case EXIT -> {
                // The step ends the run; nothing follows.
            }
        }
    }

    private static void compileDelay(
            SubProcess journey, String key, String id, StepDefinition step) {
        String timer = ActivityId.of(key, Part.TIMER);
        String elapsed = ActivityId.of(key, Part.ELAPSED);
        IntermediateCatchEvent event = new IntermediateCatchEvent();
        event.addEventDefinition(timer(ProcessVariables.WAKE_AT));
        add(journey, event, timer);
        add(journey, serviceTask(STEP_DELEGATE), elapsed);
        flow(journey, id, timer, null);
        flow(journey, timer, elapsed, null);
        next(journey, elapsed, step.next());
    }

    private static void compileWait(
            SubProcess journey, String key, String id, StepDefinition step) {
        String wait = ActivityId.of(key, Part.WAIT);
        String received = ActivityId.of(key, Part.RECEIVED);
        String timeout = ActivityId.of(key, Part.TIMEOUT);
        String lapsed = ActivityId.of(key, Part.LAPSED);
        ReceiveTask receiveTask = new ReceiveTask();
        add(journey, receiveTask, wait);
        ServiceTask receivedTask = serviceTask(STEP_DELEGATE);
        // Triggered by the event's caller: continue on a worker node, in a job of its own.
        receivedTask.setAsynchronous(true);
        add(journey, receivedTask, received);
        journey.addFlowElement(boundary(receiveTask, timeout, timer(ProcessVariables.TIMEOUT_AT)));
        add(journey, serviceTask(STEP_DELEGATE), lapsed);
        flow(journey, id, wait, null);
        flow(journey, wait, received, null);
        flow(journey, timeout, lapsed, null);
        next(journey, received, step.received());
        // A stored event found at the timeout continues with received, otherwise timedOut.
        route(
                journey,
                key,
                lapsed,
                Map.of(
                        StepOutcome.RECEIVED.name(), nullable(step.received()),
                        StepOutcome.TIMED_OUT.name(), nullable(step.timedOut())));
    }

    private static void compileWebhook(
            SubProcess journey, String key, String id, StepDefinition step) {
        String call = ActivityId.of(key, Part.CALL);
        String retry = ActivityId.of(key, Part.RETRY);
        ExternalWorkerServiceTask task = new ExternalWorkerServiceTask();
        task.setTopic(WEBHOOK_TOPIC);
        add(journey, task, call);
        IntermediateCatchEvent retryTimer = new IntermediateCatchEvent();
        retryTimer.addEventDefinition(timer(ProcessVariables.RETRY_AT));
        add(journey, retryTimer, retry);
        flow(journey, id, call, null);
        flow(journey, retry, call, null);
        route(
                journey,
                key,
                call,
                Map.of(
                        StepOutcome.DELIVERED.name(),
                        nullable(step.next()),
                        StepOutcome.FAILED.name(),
                        nullable(step.failed()),
                        ProcessVariables.RETRY,
                        RETRY_TARGET));
    }

    /**
     * Connects {@code from} to the targets of its outcomes. Only outcomes with a branch get a flow
     * (the delegate ends the run for the others): none needs nothing, one is an unconditional flow
     * (BPMN forbids a condition on a gateway's only flow), several go through an exclusive gateway
     * on the {@code outcome} variable.
     */
    private static void route(
            SubProcess journey, String key, String from, Map<String, String> branches) {
        Map<String, String> present = new TreeMap<>();
        branches.forEach((outcome, target) -> {
            if (!target.isEmpty()) {
                present.put(
                        outcome,
                        target.equals(RETRY_TARGET)
                                ? ActivityId.of(key, Part.RETRY)
                                : ActivityId.of(target, Part.STEP));
            }
        });

        if (present.size() == 1) {
            flow(journey, from, present.values().iterator().next(), null);
        } else if (present.size() > 1) {
            String route = ActivityId.of(key, Part.ROUTE);
            add(journey, new ExclusiveGateway(), route);
            flow(journey, from, route, null);
            present.forEach((outcome, target) -> flow(journey, route, target, outcomeIs(outcome)));
        }
    }

    private static void next(SubProcess journey, String from, String next) {
        if (next != null) {
            flow(journey, from, ActivityId.of(next, Part.STEP), null);
        }
    }

    /** Map.of rejects nulls; an empty string marks a missing branch. */
    private static String nullable(String branch) {
        return branch == null ? "" : branch;
    }

    private static String outcomeIs(String outcome) {
        return "${" + ProcessVariables.OUTCOME + " == '" + outcome + "'}";
    }

    private static ServiceTask serviceTask(String delegate) {
        ServiceTask task = new ServiceTask();
        task.setImplementationType(ImplementationType.IMPLEMENTATION_TYPE_DELEGATEEXPRESSION);
        task.setImplementation("${" + delegate + "}");

        return task;
    }

    private static TimerEventDefinition timer(String dateVariable) {
        TimerEventDefinition timer = new TimerEventDefinition();
        timer.setTimeDate("${" + dateVariable + "}");

        return timer;
    }

    private static BoundaryEvent boundary(Activity activity, String id, EventDefinition event) {
        BoundaryEvent boundary = new BoundaryEvent();
        boundary.setId(id);
        boundary.setAttachedToRef(activity);
        boundary.setAttachedToRefId(activity.getId());
        boundary.setCancelActivity(true);
        boundary.addEventDefinition(event);

        return boundary;
    }

    private static void add(FlowElementsContainer container, FlowElement element, String id) {
        element.setId(id);
        container.addFlowElement(element);
    }

    private static void flow(
            FlowElementsContainer container, String from, String to, String condition) {
        SequenceFlow flow = new SequenceFlow(from, to);
        flow.setId("flow_" + container.getFlowElements().size() + "_" + from);
        flow.setConditionExpression(condition);
        container.addFlowElement(flow);
    }
}
