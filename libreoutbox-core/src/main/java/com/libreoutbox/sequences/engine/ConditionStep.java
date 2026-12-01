// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.common.predicate.Predicates;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@code CONDITION}: evaluates the predicate over {@code contact.*}, {@code event.*} and {@code
 * run.data.*} and continues with {@code yes} or {@code no}.
 */
@Component
@RequiredArgsConstructor
public class ConditionStep implements StepExecutor {
    private final ContactService contacts;

    @Override
    public StepType type() {
        return StepType.CONDITION;
    }

    @Override
    public StepResult execute(StepContext context) {
        boolean matches =
                Predicates.matches(
                        context.step().condition(),
                        context.variables(contacts.variables(context.contact())));

        return matches
                ? new StepResult.Advance(StepOutcome.YES, context.step().yes(), null)
                : new StepResult.Advance(StepOutcome.NO, context.step().no(), null);
    }
}
