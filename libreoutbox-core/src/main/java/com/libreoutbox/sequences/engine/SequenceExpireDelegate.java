// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.sequences.service.SequenceStepRunner;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

/**
 * Ends a run whose {@code maxLifetime} passed ({@code ${sequenceExpire}}, after the lifetime timer
 * interrupted the journey).
 */
@Component(SequenceCompiler.EXPIRE_DELEGATE)
@RequiredArgsConstructor
public class SequenceExpireDelegate implements JavaDelegate {
    private final SequenceStepRunner runner;

    @Override
    public void execute(DelegateExecution execution) {
        runner.expire(
                UUID.fromString(execution.getTenantId()),
                UUID.fromString(execution.getProcessInstanceId()));
    }
}
