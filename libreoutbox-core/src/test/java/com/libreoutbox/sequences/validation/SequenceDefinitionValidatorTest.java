// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.sequences.model.DefinitionProblem;
import com.libreoutbox.sequences.model.Reentry;
import com.libreoutbox.sequences.model.SequenceDefinition;
import jakarta.validation.Validation;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class SequenceDefinitionValidatorTest {
    private final SequenceDefinitionValidator validator =
            new SequenceDefinitionValidator(
                    Validation.buildDefaultValidatorFactory().getValidator(),
                    Clock.fixed(Instant.parse("2026-11-28T10:00:00Z"), ZoneOffset.UTC));

    private static final Map<String, Object> SUBSCRIBED =
            Map.of("path", "contact.subscribed", "op", "eq", "value", true);

    private static Map<String, Object> step(Object... keysAndValues) {
        Map<String, Object> step = new LinkedHashMap<>();

        for (int index = 0; index < keysAndValues.length; index += 2) {
            step.put((String) keysAndValues[index], keysAndValues[index + 1]);
        }

        return step;
    }

    private static Map<String, Object> definition(Map<String, Object> trigger, Object... steps) {
        Map<String, Object> definition = new LinkedHashMap<>();
        definition.put("trigger", trigger);
        definition.put("start", steps[0]);
        definition.put("steps", step(steps));

        return definition;
    }

    private static Map<String, Object> event() {
        return Map.of("type", "EVENT", "event", "user.signed_up");
    }

    private static Map<String, Object> eventWhere(Map<String, Object> condition) {
        return Map.of("type", "EVENT", "event", "user.signed_up", "condition", condition);
    }

    private List<DefinitionProblem> validate(Map<String, Object> definition) {
        return validator.validate(Json.convert(definition, SequenceDefinition.class));
    }

    @Test
    void given_eventTriggerWithCondition_when_validate_then_valid() {
        // GIVEN
        Map<String, Object> condition =
                Map.of(
                        "all",
                        List.of(
                                SUBSCRIBED,
                                Map.of("path", "event.data.plan", "op", "eq", "value", "pro")));

        // WHEN
        List<DefinitionProblem> problems =
                validate(definition(eventWhere(condition), "a", step("type", "EXIT")));

        // THEN
        assertThat(problems).isEmpty();
    }

    @Test
    void given_contractExample_when_validate_then_valid() {
        // GIVEN
        Map<String, Object> definition =
                definition(
                        event(),
                        "welcome",
                        step(
                                "type",
                                "SEND_EMAIL",
                                "template",
                                "welcome",
                                "next",
                                "wait",
                                "failed",
                                "end",
                                "suppressed",
                                "end"),
                        "wait",
                        step("type", "DELAY", "duration", "P2D", "next", "check"),
                        "check",
                        step(
                                "type",
                                "CONDITION",
                                "condition",
                                Map.of(
                                        "path",
                                        "contact.attributes.plan",
                                        "op",
                                        "eq",
                                        "value",
                                        "pro"),
                                "yes",
                                "end",
                                "no",
                                "nudge"),
                        "nudge",
                        step(
                                "type",
                                "WAIT_FOR_EVENT",
                                "event",
                                "plan.upgraded",
                                "timeout",
                                "P7D",
                                "received",
                                "thanks",
                                "timedOut",
                                "notify"),
                        "notify",
                        step(
                                "type", "WEBHOOK", "webhook", "crm", "method", "POST", "next",
                                "end", "failed", "end"),
                        "thanks",
                        step(
                                "type",
                                "UPDATE_CONTACT",
                                "attributes",
                                Map.of("upgraded", true),
                                "next",
                                "end"),
                        "end",
                        step("type", "EXIT", "reason", "done"));
        definition.put("maxLifetime", "P30D");
        definition.put("layout", Map.of("welcome", Map.of("x", 0, "y", 0)));

        // WHEN
        List<DefinitionProblem> problems = validate(definition);

        // THEN
        assertThat(problems).isEmpty();
        assertThat(Json.convert(definition, SequenceDefinition.class).reentry())
                .isEqualTo(Reentry.ONCE);
    }

    static Stream<Arguments> invalidDefinitions() {
        Map<String, Object> exit = step("type", "EXIT");
        Map<String, Object> missingLifetime = definition(event(), "a", exit);
        missingLifetime.put("maxLifetime", "P731D");
        Map<String, Object> missingStart = definition(event(), "a", exit);
        missingStart.put("start", "nope");

        return Stream.of(
                Arguments.of(missingStart, "start", "must name an existing step"),
                Arguments.of(missingLifetime, "maxLifetime", "must not exceed 730 days"),
                Arguments.of(
                        definition(event(), "a", step("type", "DELAY", "duration", "P366D")),
                        "steps.a.duration",
                        "must not exceed 365 days"),
                Arguments.of(
                        definition(event(), "a", step("type", "DELAY", "duration", "-PT1M")),
                        "steps.a.duration",
                        "positive"),
                Arguments.of(
                        definition(event(), "a", step("type", "DELAY")),
                        "steps.a.duration",
                        "is required for DELAY"),
                Arguments.of(
                        definition(event(), "a", step("type", "EXIT", "template", "x")),
                        "steps.a.template",
                        "is not allowed for EXIT"),
                Arguments.of(
                        definition(
                                event(),
                                "a",
                                step("type", "SEND_EMAIL", "template", "x", "next", "b")),
                        "steps.a.next",
                        "must name an existing step"),
                Arguments.of(
                        definition(event(), "a", exit, "b", exit),
                        "steps.b",
                        "is not reachable from start"),
                Arguments.of(definition(event(), "A", exit), "steps.A", "keys must be"),
                Arguments.of(
                        definition(
                                event(),
                                "a",
                                step(
                                        "type",
                                        "CONDITION",
                                        "condition",
                                        Map.of("path", "workspace.x", "op", "eq", "value", 1))),
                        "steps.a.condition",
                        "may only read"),
                Arguments.of(
                        definition(event(), "a", step("type", "CONDITION", "condition", Map.of())),
                        "steps.a.condition",
                        "non-empty"),
                Arguments.of(
                        definition(
                                event(),
                                "a",
                                step("type", "WEBHOOK", "webhook", "crm", "method", "GET")),
                        "steps.a.method",
                        "POST, PUT or PATCH"),
                Arguments.of(
                        definition(event(), "a", step("type", "UPDATE_CONTACT")),
                        "steps.a",
                        "must set attributes or subscribed"),
                Arguments.of(
                        definition(
                                event(),
                                "a",
                                step(
                                        "type",
                                        "WAIT_FOR_EVENT",
                                        "event",
                                        "bad name",
                                        "timeout",
                                        "P1D")),
                        "steps.a.event",
                        "letters"),
                Arguments.of(
                        definition(
                                event(),
                                "a",
                                step("type", "SEND_EMAIL", "template", "x", "next", "b"),
                                "b",
                                step(
                                        "type",
                                        "CONDITION",
                                        "condition",
                                        Map.of("path", "run.data.x", "op", "exists"),
                                        "yes",
                                        "a")),
                        "steps.b",
                        "cycle without a DELAY"),
                Arguments.of(
                        definition(Map.of("type", "EVENT"), "a", exit),
                        "trigger.event",
                        "is required for EVENT"),
                Arguments.of(
                        definition(eventWhere(Map.of()), "a", exit),
                        "trigger.condition",
                        "non-empty predicate"),
                Arguments.of(
                        definition(
                                eventWhere(Map.of("path", "run.data.x", "op", "exists")),
                                "a",
                                exit),
                        "trigger.condition",
                        "may only read contact, event"),
                Arguments.of(
                        definition(
                                eventWhere(
                                        Map.of(
                                                "path",
                                                "contact.email",
                                                "op",
                                                "like",
                                                "value",
                                                "x")),
                                "a",
                                exit),
                        "trigger.condition",
                        "op"),
                Arguments.of(
                        definition(Map.of("type", "MANUAL", "condition", SUBSCRIBED), "a", exit),
                        "trigger.condition",
                        "is not allowed for MANUAL"),
                Arguments.of(
                        definition(
                                Map.of(
                                        "type",
                                        "SCHEDULE",
                                        "cron",
                                        "0 0 9 * * *",
                                        "timezone",
                                        "UTC",
                                        "condition",
                                        SUBSCRIBED),
                                "a",
                                exit),
                        "trigger.condition",
                        "is not allowed for SCHEDULE"),
                Arguments.of(
                        definition(Map.of("type", "MANUAL", "event", "x"), "a", exit),
                        "trigger.event",
                        "is not allowed for MANUAL"),
                Arguments.of(
                        definition(
                                Map.of(
                                        "type",
                                        "EVENT",
                                        "event",
                                        "x",
                                        "audienceId",
                                        "0193a0b4-0000-7000-8000-000000000000"),
                                "a",
                                exit),
                        "trigger.audienceId",
                        "is not allowed"),
                Arguments.of(
                        definition(
                                Map.of(
                                        "type",
                                        "SCHEDULE",
                                        "cron",
                                        "0 */5 * * * *",
                                        "timezone",
                                        "UTC"),
                                "a",
                                exit),
                        "trigger.cron",
                        "every 15 minutes"),
                Arguments.of(
                        definition(
                                Map.of("type", "SCHEDULE", "cron", "not a cron", "timezone", "UTC"),
                                "a",
                                exit),
                        "trigger.cron",
                        "six-field"),
                Arguments.of(
                        definition(
                                Map.of(
                                        "type",
                                        "SCHEDULE",
                                        "cron",
                                        "0 0 9 * * *",
                                        "timezone",
                                        "Mars/Base"),
                                "a",
                                exit),
                        "trigger.timezone",
                        "time zone"),
                Arguments.of(
                        definition(Map.of("type", "SCHEDULE", "cron", "0 0 9 * * *"), "a", exit),
                        "trigger.timezone",
                        "is required for SCHEDULE"));
    }

    @ParameterizedTest
    @MethodSource("invalidDefinitions")
    void given_invalidDefinition_when_validate_then_problemAtPath(
            Map<String, Object> definition, String path, String message) {
        // GIVEN
        // WHEN
        List<DefinitionProblem> problems = validate(definition);

        // THEN
        assertThat(problems)
                .anySatisfy(problem -> {
                    assertThat(problem.path()).isEqualTo(path);
                    assertThat(problem.message()).contains(message);
                });
    }

    @Test
    void given_missingPartsOrNull_when_validate_then_reported() {
        // GIVEN
        Map<String, Object> empty = new LinkedHashMap<>();

        // WHEN
        List<DefinitionProblem> problems = validate(empty);

        // THEN
        assertThat(problems)
                .extracting(DefinitionProblem::path)
                .contains("trigger", "start", "steps");
        assertThat(validator.validate(null))
                .containsExactly(new DefinitionProblem("", "is required"));
    }

    @Test
    void given_tooManyStepsOrLargeLayout_when_validate_then_limitsReported() {
        // GIVEN
        Map<String, Object> steps = new LinkedHashMap<>();

        for (int index = 0; index <= SequenceDefinition.MAX_STEPS; index++) {
            steps.put("s" + index, step("type", "EXIT"));
        }

        Map<String, Object> definition = definition(event(), "s0", step("type", "EXIT"));
        definition.put("steps", steps);
        definition.put("layout", Map.of("notes", "x".repeat(70_000)));

        // WHEN
        List<DefinitionProblem> problems = validate(definition);

        // THEN
        assertThat(problems).extracting(DefinitionProblem::path).contains("steps", "layout");
    }

    @Test
    void given_delayInCycle_when_validate_then_cycleAllowed() {
        // GIVEN
        Map<String, Object> definition =
                definition(
                        event(),
                        "check",
                        step(
                                "type",
                                "CONDITION",
                                "condition",
                                Map.of("path", "event.data.x", "op", "exists"),
                                "yes",
                                "wait"),
                        "wait",
                        step("type", "DELAY", "duration", "PT1H", "next", "check"));

        // WHEN
        List<DefinitionProblem> problems = validate(definition);

        // THEN
        assertThat(problems).isEmpty();
    }
}
