// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

import com.libreoutbox.contacts.model.ContactSnapshot;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Everything a step executor needs to execute one step of a run.
 *
 * @param stepCount the number of the step execution within the run; unique per execution, stable
 *     across retries of the same execution
 * @param attempt the retry attempt of this execution (0 for the first)
 * @param event the run's event as {@code {name, data}} (empty for manual and scheduled runs)
 * @param runData the run's own data
 */
public record StepContext(
        UUID workspaceId,
        UUID sequenceId,
        String sequenceKey,
        UUID runId,
        String stepKey,
        StepDefinition step,
        int stepCount,
        int attempt,
        ContactSnapshot contact,
        Map<String, Object> event,
        Map<String, Object> runData,
        Instant now) {

    /** The same context at another time (an external step completing after its call). */
    public StepContext withNow(Instant time) {
        return new StepContext(
                workspaceId,
                sequenceId,
                sequenceKey,
                runId,
                stepKey,
                step,
                stepCount,
                attempt,
                contact,
                event,
                runData,
                time);
    }

    /** Identifies this step execution; side effects use it so retries never repeat them. */
    public String executionKey() {
        return "run:" + runId + ":" + stepKey + ":" + stepCount;
    }

    /** The predicate variables {@code event.*} and {@code run.*} (contact variables are added). */
    public Map<String, Object> variables(Map<String, Object> contactVariables) {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("contact", contactVariables);
        variables.put("event", event);
        variables.put("run", Map.of("data", runData));

        return variables;
    }
}
