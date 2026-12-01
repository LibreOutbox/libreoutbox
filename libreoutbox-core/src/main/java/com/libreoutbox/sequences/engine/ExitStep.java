// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;
import org.springframework.stereotype.Component;

/** {@code EXIT}: ends the run as {@code EXITED} with the step's reason. */
@Component
public class ExitStep implements StepExecutor {
    static final String DEFAULT_REASON = "exit";

    @Override
    public StepType type() {
        return StepType.EXIT;
    }

    @Override
    public StepResult execute(StepContext context) {
        String reason = context.step().reason() == null ? DEFAULT_REASON : context.step().reason();

        return new StepResult.End(RunStatus.EXITED, StepOutcome.EXITED, reason, null);
    }
}
