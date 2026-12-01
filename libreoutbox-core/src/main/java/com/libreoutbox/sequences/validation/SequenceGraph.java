// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.validation;

import com.libreoutbox.sequences.model.DefinitionProblem;
import com.libreoutbox.sequences.model.SequenceDefinition;
import com.libreoutbox.sequences.model.StepDefinition;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Graph rules of a definition: {@code start} and every branch target name existing steps, every
 * step is reachable from {@code start}, and every cycle passes a {@code DELAY} or {@code
 * WAIT_FOR_EVENT} step, so no run can loop without pausing.
 */
final class SequenceGraph {
    private SequenceGraph() {}

    static List<DefinitionProblem> problems(SequenceDefinition definition) {
        List<DefinitionProblem> problems = new ArrayList<>();
        Map<String, StepDefinition> steps = definition.steps();
        checkTargets(definition, problems);

        if (steps.containsKey(definition.start())) {
            checkReachable(definition, problems);
        }

        checkInstantCycles(steps, problems);

        return problems;
    }

    private static void checkTargets(
            SequenceDefinition definition, List<DefinitionProblem> problems) {
        if (definition.start() != null
                && !definition.start().isBlank()
                && !definition.steps().containsKey(definition.start())) {
            problems.add(new DefinitionProblem("start", "must name an existing step"));
        }

        definition
                .steps()
                .forEach((key, step) -> {
                    if (step == null) {
                        return;
                    }

                    step.branches()
                            .forEach((branch, target) -> {
                                if (!definition.steps().containsKey(target)) {
                                    problems.add(
                                            new DefinitionProblem(
                                                    "steps." + key + "." + branch,
                                                    "must name an existing step"));
                                }
                            });
                });
    }

    private static void checkReachable(
            SequenceDefinition definition, List<DefinitionProblem> problems) {
        Set<String> reached = new HashSet<>();
        Deque<String> pending = new ArrayDeque<>();
        pending.add(definition.start());

        while (!pending.isEmpty()) {
            String key = pending.poll();

            if (reached.add(key)) {
                pending.addAll(successors(definition.steps(), key));
            }
        }

        for (String key : definition.steps().keySet()) {
            if (!reached.contains(key)) {
                problems.add(new DefinitionProblem("steps." + key, "is not reachable from start"));
            }
        }
    }

    /**
     * Finds cycles among the steps that do not pause (depth-first search with colouring); each
     * cycle is reported once, at the step where it was closed.
     */
    private static void checkInstantCycles(
            Map<String, StepDefinition> steps, List<DefinitionProblem> problems) {
        Map<String, Boolean> state = new HashMap<>();

        for (String key : steps.keySet()) {
            if (!state.containsKey(key)) {
                visit(steps, key, state, new LinkedHashSet<>(), problems);
            }
        }
    }

    /**
     * {@code state}: absent = unvisited, {@code false} = on the current path, {@code true} = done.
     */
    private static void visit(
            Map<String, StepDefinition> steps,
            String key,
            Map<String, Boolean> state,
            Set<String> path,
            List<DefinitionProblem> problems) {
        StepDefinition step = steps.get(key);

        if (step == null || step.type() == null || step.type().pauses()) {
            state.put(key, true);

            return;
        }

        state.put(key, false);
        path.add(key);

        for (String next : successors(steps, key)) {
            Boolean nextState = state.get(next);

            if (Boolean.FALSE.equals(nextState)) {
                problems.add(
                        new DefinitionProblem(
                                "steps." + key,
                                "closes a cycle without a DELAY or WAIT_FOR_EVENT step: "
                                        + cycle(path, next)));
            } else if (nextState == null) {
                visit(steps, next, state, path, problems);
            }
        }

        path.remove(key);
        state.put(key, true);
    }

    private static String cycle(Set<String> path, String start) {
        List<String> keys = new ArrayList<>();
        boolean inCycle = false;

        for (String key : path) {
            inCycle |= key.equals(start);

            if (inCycle) {
                keys.add(key);
            }
        }

        keys.add(start);

        return String.join(" -> ", keys);
    }

    private static List<String> successors(Map<String, StepDefinition> steps, String key) {
        StepDefinition step = steps.get(key);

        if (step == null) {
            return List.of();
        }

        return step.branches().values().stream().filter(steps::containsKey).distinct().toList();
    }
}
