// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.sequences.model.SequenceDefinition;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.flowable.bpmn.converter.BpmnXMLConverter;
import org.flowable.bpmn.model.BoundaryEvent;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.ExternalWorkerServiceTask;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.ServiceTask;
import org.flowable.bpmn.model.SubProcess;
import org.flowable.common.engine.api.io.InputStreamProvider;
import org.flowable.validation.ProcessValidatorFactory;
import org.flowable.validation.ValidationError;
import org.junit.jupiter.api.Test;

class SequenceCompilerTest {
    private static final UUID SEQUENCE = UUID.fromString("0190d7a2-1111-7000-8000-000000000001");
    private static final Pattern FIXED_EXPRESSION =
            Pattern.compile(
                    "\\$\\{(outcome == '[A-Z_]+'|wakeAt|timeoutAt|retryAt|expiresAt"
                            + "|sequenceStep|sequenceExpire)}");

    private static SequenceDefinition everyStepType() {
        return Json.read(
                Json.write(
                        Map.of(
                                "trigger",
                                Map.of("type", "EVENT", "event", "user.signed_up"),
                                "start",
                                "welcome",
                                "maxLifetime",
                                "P30D",
                                "steps",
                                Map.of(
                                        "welcome",
                                        Map.of(
                                                "type", "SEND_EMAIL",
                                                "template", "welcome",
                                                "next", "pause",
                                                "failed", "notify"),
                                        "pause",
                                        Map.of(
                                                "type", "DELAY",
                                                "duration", "P2D",
                                                "next", "check"),
                                        "check",
                                        Map.of(
                                                "type", "CONDITION",
                                                "condition",
                                                        Map.of(
                                                                "path", "contact.attributes.plan",
                                                                "op", "eq",
                                                                "value", "${evil}"),
                                                "yes", "paid",
                                                "no", "upgrade"),
                                        "upgrade",
                                        Map.of(
                                                "type", "WAIT_FOR_EVENT",
                                                "event", "plan.upgraded",
                                                "timeout", "P7D",
                                                "received", "mark"),
                                        "mark",
                                        Map.of(
                                                "type",
                                                "UPDATE_CONTACT",
                                                "attributes",
                                                Map.of("upgraded", true)),
                                        "notify",
                                        Map.of(
                                                "type", "WEBHOOK",
                                                "webhook", "crm",
                                                "next", "paid",
                                                "failed", "paid"),
                                        "paid",
                                        Map.of("type", "EXIT", "reason", "#{evil}")))),
                SequenceDefinition.class);
    }

    @Test
    void given_everyStepType_when_compile_then_validProcessWithStepElements() {
        // GIVEN
        SequenceDefinition definition = everyStepType();

        // WHEN
        BpmnModel model = SequenceCompiler.compile(SEQUENCE, "onboarding", definition);

        // THEN
        List<ValidationError> errors =
                new ProcessValidatorFactory()
                        .createDefaultProcessValidator().validate(deployed(model)).stream()
                                .filter(error -> !error.isWarning())
                                .toList();
        assertThat(errors).isEmpty();
        assertThat(model.getMainProcess().getId())
                .isEqualTo("sequence_0190d7a2111170008000000000000001");
        SubProcess journey = (SubProcess) model.getMainProcess().getFlowElement("journey");
        assertThat(journey.isAsynchronous()).isTrue();
        assertThat(model.getMainProcess().getFlowElement("lifetime"))
                .isInstanceOf(BoundaryEvent.class);
        assertThat(journey.getFlowElement("step_welcome")).isInstanceOf(ServiceTask.class);
        assertThat(journey.getFlowElement("step_welcome.route"))
                .isInstanceOf(ExclusiveGateway.class);
        assertThat(journey.getFlowElement("step_notify.call"))
                .isInstanceOf(ExternalWorkerServiceTask.class);
        assertThat(((FlowNode) journey.getFlowElement("step_upgrade.received")).isAsynchronous())
                .isTrue();
    }

    @Test
    void given_userInputLookingLikeExpressions_when_compile_then_onlyFixedExpressionsAppear() {
        // GIVEN
        SequenceDefinition definition = everyStepType();

        // WHEN
        BpmnModel model = SequenceCompiler.compile(SEQUENCE, "onboarding", definition);

        // THEN
        String xml = new String(new BpmnXMLConverter().convertToXML(model), StandardCharsets.UTF_8);
        assertThat(xml).doesNotContain("evil");
        assertThat(Pattern.compile("[$#]\\{[^}]*}").matcher(xml).results())
                .allSatisfy(match -> assertThat(match.group()).matches(FIXED_EXPRESSION));
    }

    @Test
    void given_stepWithOneOrNoBranch_when_compile_then_noConditionOrNoFlow() {
        // GIVEN
        SequenceDefinition definition = everyStepType();

        // WHEN
        BpmnModel model = SequenceCompiler.compile(SEQUENCE, "onboarding", definition);

        // THEN
        SubProcess journey = (SubProcess) model.getMainProcess().getFlowElement("journey");
        List<SequenceFlow> fromMark = outgoing(journey, "step_mark");
        List<SequenceFlow> fromWait = outgoing(journey, "step_upgrade.received");
        List<SequenceFlow> fromTimeout = outgoing(journey, "step_upgrade.lapsed");
        assertThat(fromMark).isEmpty();
        assertThat(fromWait)
                .singleElement()
                .satisfies(flow -> {
                    assertThat(flow.getTargetRef()).isEqualTo("step_mark");
                    assertThat(flow.getConditionExpression()).isNull();
                });
        assertThat(fromTimeout)
                .singleElement()
                .satisfies(flow -> {
                    assertThat(flow.getTargetRef()).isEqualTo("step_mark");
                    assertThat(flow.getConditionExpression()).isNull();
                });
        assertThat(journey.getFlowElement("step_upgrade.timedOut")).isNull();
        assertThat(outgoing(journey, "step_notify.route"))
                .extracting(SequenceFlow::getTargetRef)
                .containsExactlyInAnyOrder("step_paid", "step_paid", "step_notify.retry");
        assertThat(journey.getFlowElement("step_paid.route")).isNull();
    }

    @Test
    void given_waitWithBothBranches_when_compile_then_timeoutRoutesByOutcome() {
        // GIVEN
        SequenceDefinition definition =
                Json.read(
                        Json.write(
                                Map.of(
                                        "trigger",
                                        Map.of("type", "MANUAL"),
                                        "start",
                                        "wait",
                                        "steps",
                                        Map.of(
                                                "wait",
                                                Map.of(
                                                        "type", "WAIT_FOR_EVENT",
                                                        "event", "order.paid",
                                                        "timeout", "P1D",
                                                        "received", "paid",
                                                        "timedOut", "late"),
                                                "paid",
                                                Map.of("type", "EXIT"),
                                                "late",
                                                Map.of("type", "EXIT")))),
                        SequenceDefinition.class);

        // WHEN
        BpmnModel model = SequenceCompiler.compile(SEQUENCE, "orders", definition);

        // THEN
        SubProcess journey = (SubProcess) model.getMainProcess().getFlowElement("journey");
        assertThat(outgoing(journey, "step_wait.timeout"))
                .extracting(SequenceFlow::getTargetRef)
                .containsExactly("step_wait.lapsed");
        assertThat(outgoing(journey, "step_wait.lapsed"))
                .extracting(SequenceFlow::getTargetRef)
                .containsExactly("step_wait.route");
        assertThat(outgoing(journey, "step_wait.route"))
                .extracting(SequenceFlow::getTargetRef, SequenceFlow::getConditionExpression)
                .containsExactlyInAnyOrder(
                        tuple("step_paid", "${outcome == 'RECEIVED'}"),
                        tuple("step_late", "${outcome == 'TIMED_OUT'}"));
    }

    /** The model as the engine parses it on deployment (links flows, external task types). */
    private static BpmnModel deployed(BpmnModel model) {
        byte[] xml = new BpmnXMLConverter().convertToXML(model);

        return new BpmnXMLConverter()
                .convertToBpmnModel(
                        new InputStreamProvider() {
                            @Override
                            public InputStream getInputStream() {
                                return new ByteArrayInputStream(xml);
                            }
                        },
                        false,
                        false);
    }

    private static List<SequenceFlow> outgoing(SubProcess journey, String source) {
        return journey.getFlowElements().stream()
                .filter(SequenceFlow.class::isInstance)
                .map(SequenceFlow.class::cast)
                .filter(flow -> flow.getSourceRef().equals(source))
                .toList();
    }
}
