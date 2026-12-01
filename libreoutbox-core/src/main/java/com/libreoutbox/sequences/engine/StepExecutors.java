// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.sequences.model.StepType;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** The step executor of each step type. */
@Component
public class StepExecutors {
    private final Map<StepType, StepExecutor> executors = new EnumMap<>(StepType.class);

    public StepExecutors(List<StepExecutor> executors) {
        for (StepExecutor executor : executors) {
            if (this.executors.put(executor.type(), executor) != null) {
                throw new IllegalStateException("Duplicate executor for " + executor.type());
            }
        }

        for (StepType type : StepType.values()) {
            if (!this.executors.containsKey(type)) {
                throw new IllegalStateException("No executor for " + type);
            }
        }
    }

    public StepExecutor of(StepType type) {
        return executors.get(type);
    }
}
