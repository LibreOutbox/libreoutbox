// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.validation;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.common.predicate.PredicateValidator;
import com.libreoutbox.common.validation.IsoDurationValidator.Durations;
import com.libreoutbox.sequences.engine.ScheduleCalculator;
import com.libreoutbox.sequences.model.DefinitionProblem;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.StepDefinition;
import com.libreoutbox.sequences.model.StepType;
import com.libreoutbox.sequences.model.TriggerDefinition;
import com.libreoutbox.sequences.model.TriggerType;
import com.libreoutbox.webhooks.model.WebhookMethod;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Path;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Validates sequence definitions: field formats (Bean Validation), the fields each trigger and step
 * type requires and allows, limits, predicates, schedules and the step graph (see {@link
 * SequenceGraph}). References to templates, webhook endpoints and audiences are checked separately
 * by {@link SequenceReferences} because they may change after a draft is saved.
 */
@Component
public class SequenceDefinitionValidator {
    static final Pattern STEP_KEY = Pattern.compile("[a-z0-9][a-z0-9_-]{0,63}");
    static final Duration MAX_WAIT = Duration.ofDays(365);
    static final Duration MAX_LIFETIME = Duration.ofDays(730);
    static final int MAX_DEFINITION_CHARS = 262_144;
    static final int MAX_LAYOUT_CHARS = 65_536;

    private static final Set<String> PREDICATE_PREFIXES = Set.of("contact", "event", "run");
    private static final Set<String> TRIGGER_PREDICATE_PREFIXES = Set.of("contact", "event");
    private static final Map<StepType, List<String>> REQUIRED = new EnumMap<>(StepType.class);
    private static final Map<StepType, List<String>> ALLOWED = new EnumMap<>(StepType.class);

    static {
        rule(StepType.SEND_EMAIL, List.of("template"), List.of("next", "failed", "suppressed"));
        rule(StepType.DELAY, List.of("duration"), List.of("next"));
        rule(StepType.WAIT_FOR_EVENT, List.of("event", "timeout"), List.of("received", "timedOut"));
        rule(StepType.CONDITION, List.of("condition"), List.of("yes", "no"));
        rule(StepType.WEBHOOK, List.of("webhook"), List.of("method", "next", "failed"));
        rule(StepType.UPDATE_CONTACT, List.of(), List.of("attributes", "subscribed", "next"));
        rule(StepType.EXIT, List.of(), List.of("reason"));
    }

    private final Validator validator;
    private final Clock clock;

    public SequenceDefinitionValidator(Validator validator, Clock clock) {
        this.validator = validator;
        this.clock = clock;
    }

    /** Returns every problem found; an empty list means the definition is valid. */
    public List<DefinitionProblem> validate(SequenceDefinition definition) {
        if (definition == null) {
            return List.of(new DefinitionProblem("", "is required"));
        }

        List<DefinitionProblem> problems = new ArrayList<>();
        problems.addAll(fieldProblems(definition));
        checkSize(definition, problems);
        checkTrigger(definition.trigger(), problems);
        checkLifetime(definition.maxLifetime(), problems);

        if (definition.steps() != null && !definition.steps().isEmpty()) {
            checkSteps(definition.steps(), problems);
            problems.addAll(SequenceGraph.problems(definition));
        }

        return problems.stream().distinct().toList();
    }

    private List<DefinitionProblem> fieldProblems(SequenceDefinition definition) {
        return validator.validate(definition).stream()
                .map(violation ->
                        new DefinitionProblem(
                                path(violation.getPropertyPath()), message(violation)))
                .sorted(Comparator.comparing(DefinitionProblem::path))
                .toList();
    }

    private static void checkSize(SequenceDefinition definition, List<DefinitionProblem> problems) {
        if (Json.write(definition).length() > MAX_DEFINITION_CHARS) {
            problems.add(
                    new DefinitionProblem(
                            "", "must not exceed " + MAX_DEFINITION_CHARS + " characters as JSON"));
        }

        if (definition.layout() != null
                && Json.write(definition.layout()).length() > MAX_LAYOUT_CHARS) {
            problems.add(
                    new DefinitionProblem(
                            "layout",
                            "must not exceed " + MAX_LAYOUT_CHARS + " characters as JSON"));
        }
    }

    private void checkTrigger(TriggerDefinition trigger, List<DefinitionProblem> problems) {
        if (trigger == null || trigger.type() == null) {
            return;
        }

        boolean event = trigger.type() == TriggerType.EVENT;
        boolean schedule = trigger.type() == TriggerType.SCHEDULE;
        presence(problems, "trigger.event", trigger.event(), event, trigger.type());
        presence(problems, "trigger.cron", trigger.cron(), schedule, trigger.type());
        presence(problems, "trigger.timezone", trigger.timezone(), schedule, trigger.type());

        if (!schedule && trigger.audienceId() != null) {
            problems.add(
                    new DefinitionProblem(
                            "trigger.audienceId", "is not allowed for " + trigger.type()));
        }

        if (event) {
            checkCondition(
                    "trigger.condition", trigger.condition(), TRIGGER_PREDICATE_PREFIXES, problems);
        } else if (trigger.condition() != null) {
            problems.add(
                    new DefinitionProblem(
                            "trigger.condition", "is not allowed for " + trigger.type()));
        }

        if (schedule && trigger.cron() != null && trigger.timezone() != null) {
            String problem =
                    ScheduleCalculator.problem(trigger.cron(), trigger.timezone(), clock.instant());

            if (problem != null) {
                problems.add(new DefinitionProblem("trigger.cron", problem));
            }
        }
    }

    private static void presence(
            List<DefinitionProblem> problems,
            String path,
            Object value,
            boolean required,
            TriggerType type) {
        if (required && value == null) {
            problems.add(new DefinitionProblem(path, "is required for " + type));
        } else if (!required && value != null) {
            problems.add(new DefinitionProblem(path, "is not allowed for " + type));
        }
    }

    private static void checkLifetime(String maxLifetime, List<DefinitionProblem> problems) {
        Duration lifetime = Durations.parsePositive(maxLifetime);

        if (lifetime != null && lifetime.compareTo(MAX_LIFETIME) > 0) {
            problems.add(
                    new DefinitionProblem(
                            "maxLifetime",
                            "must not exceed " + MAX_LIFETIME.toDays() + " days (P730D)"));
        }
    }

    private static void checkSteps(
            Map<String, StepDefinition> steps, List<DefinitionProblem> problems) {
        steps.forEach((key, step) -> {
            String path = "steps." + key;

            if (key == null || !STEP_KEY.matcher(key).matches()) {
                problems.add(
                        new DefinitionProblem(
                                path,
                                "keys must be 1-64 lowercase letters, digits, '_' or '-',"
                                        + " starting with a letter or digit"));
            }

            if (step != null && step.type() != null) {
                checkFields(path, step, problems);
                checkValues(path, step, problems);
            }
        });
    }

    private static void checkFields(
            String path, StepDefinition step, List<DefinitionProblem> problems) {
        Map<String, Object> present = step.presentFields();

        for (String field : REQUIRED.get(step.type())) {
            if (!present.containsKey(field)) {
                problems.add(
                        new DefinitionProblem(
                                path + "." + field, "is required for " + step.type()));
            }
        }

        for (String field : present.keySet()) {
            if (!REQUIRED.get(step.type()).contains(field)
                    && !ALLOWED.get(step.type()).contains(field)) {
                problems.add(
                        new DefinitionProblem(
                                path + "." + field, "is not allowed for " + step.type()));
            }
        }
    }

    private static void checkValues(
            String path, StepDefinition step, List<DefinitionProblem> problems) {
        switch (step.type()) {
            case DELAY -> checkWait(path + ".duration", step.duration(), problems);
            case WAIT_FOR_EVENT -> checkWait(path + ".timeout", step.timeout(), problems);
            case CONDITION ->
                    checkCondition(
                            path + ".condition", step.condition(), PREDICATE_PREFIXES, problems);
            case WEBHOOK -> checkMethod(path + ".method", step.method(), problems);
            case UPDATE_CONTACT -> checkUpdate(path, step, problems);
            default -> {
                // SEND_EMAIL and EXIT have no value rules beyond their field formats.
            }
        }
    }

    private static void checkWait(String path, String value, List<DefinitionProblem> problems) {
        Duration duration = Durations.parsePositive(value);

        if (duration != null && duration.compareTo(MAX_WAIT) > 0) {
            problems.add(
                    new DefinitionProblem(
                            path, "must not exceed " + MAX_WAIT.toDays() + " days (P365D)"));
        }
    }

    private static void checkCondition(
            String path,
            Map<String, Object> condition,
            Set<String> prefixes,
            List<DefinitionProblem> problems) {
        if (condition == null) {
            return;
        }

        if (condition.isEmpty()) {
            problems.add(new DefinitionProblem(path, "must be a non-empty predicate"));

            return;
        }

        PredicateValidator.validate(condition, prefixes)
                .forEach(problem -> problems.add(new DefinitionProblem(path, problem)));
    }

    private static void checkMethod(String path, String method, List<DefinitionProblem> problems) {
        if (method != null && WebhookMethod.parse(method).isEmpty()) {
            problems.add(new DefinitionProblem(path, "must be POST, PUT or PATCH"));
        }
    }

    private static void checkUpdate(
            String path, StepDefinition step, List<DefinitionProblem> problems) {
        boolean noAttributes = step.attributes() == null || step.attributes().isEmpty();

        if (noAttributes && step.subscribed() == null) {
            problems.add(new DefinitionProblem(path, "must set attributes or subscribed"));
        }
    }

    /** Turns a Bean Validation path such as {@code steps[welcome].template} into dotted form. */
    static String path(Path propertyPath) {
        StringBuilder path = new StringBuilder();

        for (Path.Node node : propertyPath) {
            if (node.getKey() != null) {
                append(path, String.valueOf(node.getKey()));
            } else if (node.getIndex() != null) {
                append(path, String.valueOf(node.getIndex()));
            }

            if (node.getName() != null && !node.getName().startsWith("<")) {
                append(path, node.getName());
            }
        }

        return path.toString();
    }

    private static void append(StringBuilder path, String segment) {
        if (!path.isEmpty()) {
            path.append('.');
        }

        path.append(segment);
    }

    private static String message(ConstraintViolation<?> violation) {
        return violation.getMessage();
    }

    private static void rule(StepType type, List<String> required, List<String> optional) {
        REQUIRED.put(type, required);
        ALLOWED.put(type, optional);
    }
}
