// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.messaging.entity.CampaignMessageCounter;
import com.libreoutbox.messaging.entity.DailyCounterKey;
import com.libreoutbox.messaging.entity.MessageDailyCounter;
import com.libreoutbox.messaging.repository.CampaignCounterRepository;
import com.libreoutbox.messaging.repository.MessageCounterRepository;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates missing counter rows in their own transaction, so a concurrent creation (a duplicate key)
 * never fails the transaction that counts.
 *
 * <p>The duplicate is caught outside the inner transaction: caught inside, the inner transaction is
 * already marked rollback-only and its commit throws {@code UnexpectedRollbackException} from the
 * counting transaction's {@code beforeCommit}, which Spring treats as a failed commit without
 * rolling back, leaking the connection with its row locks (found by the load test: the delivery
 * lane stayed locked until the node restarted).
 */
@Component
public class CounterRows {
    private final MessageCounterRepository daily;
    private final CampaignCounterRepository campaigns;
    private final TransactionTemplate isolated;

    public CounterRows(
            MessageCounterRepository daily,
            CampaignCounterRepository campaigns,
            PlatformTransactionManager transactionManager) {
        this.daily = daily;
        this.campaigns = campaigns;
        this.isolated = new TransactionTemplate(transactionManager);
        this.isolated.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void ensureDaily(UUID workspaceId, LocalDate day) {
        DailyCounterKey key = new DailyCounterKey(workspaceId, day);

        createIgnoringDuplicates(() -> {
            if (!daily.existsById(key)) {
                daily.saveAndFlush(new MessageDailyCounter(key));
            }
        });
    }

    public void ensureCampaign(UUID workspaceId, UUID campaignId) {
        createIgnoringDuplicates(() -> {
            if (!campaigns.existsById(campaignId)) {
                campaigns.saveAndFlush(new CampaignMessageCounter(campaignId, workspaceId));
            }
        });
    }

    private void createIgnoringDuplicates(Runnable create) {
        try {
            isolated.executeWithoutResult(status -> create.run());
        } catch (DataIntegrityViolationException exception) {
            // Another transaction created the row first; the inner transaction was rolled back.
        }
    }
}
