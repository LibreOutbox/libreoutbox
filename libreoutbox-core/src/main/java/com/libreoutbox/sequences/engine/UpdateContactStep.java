// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.engine;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.sequences.model.RunStatus;
import com.libreoutbox.sequences.model.StepContext;
import com.libreoutbox.sequences.model.StepOutcome;
import com.libreoutbox.sequences.model.StepResult;
import com.libreoutbox.sequences.model.StepType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code UPDATE_CONTACT}: merges the attributes (a null value removes one) and changes the
 * subscription when {@code subscribed} is set. Runs in its own transaction so a rejected update
 * (for example attributes over the size limit) fails the run instead of rolling it back.
 */
@Component
public class UpdateContactStep implements StepExecutor {
    static final String REASON = "update-contact-failed";

    private final ContactService contacts;
    private final TransactionTemplate newTransaction;

    public UpdateContactStep(ContactService contacts, PlatformTransactionManager manager) {
        this.contacts = contacts;
        this.newTransaction = new TransactionTemplate(manager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public StepType type() {
        return StepType.UPDATE_CONTACT;
    }

    @Override
    public StepResult execute(StepContext context) {
        try {
            newTransaction.executeWithoutResult(status ->
                    contacts.applyUpdate(
                            context.workspaceId(),
                            context.contact().id(),
                            context.step().attributes(),
                            context.step().subscribed()));

            return new StepResult.Advance(StepOutcome.UPDATED, context.step().next(), null);
        } catch (ApiException exception) {
            return new StepResult.End(
                    RunStatus.FAILED, StepOutcome.FAILED, REASON, exception.code().name());
        }
    }
}
