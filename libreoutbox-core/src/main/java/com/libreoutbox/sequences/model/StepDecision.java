// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

import java.util.Map;

/**
 * What the process instance does after a step ran: continue with the given process variables, or
 * end because the step ended the run in the read model.
 *
 * @param runEnded whether the run has ended (the process instance must end too)
 * @param variables process variables to set before continuing (empty when the run ended)
 */
public record StepDecision(boolean runEnded, Map<String, Object> variables) {
    public StepDecision {
        variables = Map.copyOf(variables);
    }

    public static StepDecision ended() {
        return new StepDecision(true, Map.of());
    }

    public static StepDecision proceed(Map<String, Object> variables) {
        return new StepDecision(false, variables);
    }
}
