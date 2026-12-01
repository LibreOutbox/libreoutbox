// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static com.libreoutbox.messaging.service.MessagingFixtures.WORKSPACE;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.messaging.entity.CampaignMessageCounter;
import com.libreoutbox.messaging.entity.DailyCounterKey;
import com.libreoutbox.messaging.entity.MessageDailyCounter;
import com.libreoutbox.messaging.repository.CampaignCounterRepository;
import com.libreoutbox.messaging.repository.MessageCounterRepository;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

class CounterRowsTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 29);
    private static final UUID CAMPAIGN = UUID.fromString("018f0000-0000-7000-8000-0000000000c1");

    private final MessageCounterRepository daily = mock(MessageCounterRepository.class);
    private final CampaignCounterRepository campaigns = mock(CampaignCounterRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final TransactionStatus status = new SimpleTransactionStatus();
    private final CounterRows rows = new CounterRows(daily, campaigns, transactions);

    @Test
    void given_rowCreatedConcurrently_when_ensureDaily_then_innerTransactionRolledBackSilently() {
        // GIVEN
        when(transactions.getTransaction(any())).thenReturn(status);
        when(daily.saveAndFlush(any(MessageDailyCounter.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        // WHEN
        assertThatNoException().isThrownBy(() -> rows.ensureDaily(WORKSPACE, DAY));

        // THEN
        verify(transactions).rollback(status);
        verify(transactions, never()).commit(any());
    }

    @Test
    void given_missingRow_when_ensureDaily_then_createdInOwnCommittedTransaction() {
        // GIVEN
        when(transactions.getTransaction(any())).thenReturn(status);
        when(daily.existsById(new DailyCounterKey(WORKSPACE, DAY))).thenReturn(false);

        // WHEN
        rows.ensureDaily(WORKSPACE, DAY);

        // THEN
        verify(daily).saveAndFlush(any(MessageDailyCounter.class));
        verify(transactions).commit(status);
    }

    @Test
    void given_existingRow_when_ensureCampaign_then_nothingInserted() {
        // GIVEN
        when(transactions.getTransaction(any())).thenReturn(status);
        when(campaigns.existsById(CAMPAIGN)).thenReturn(true);

        // WHEN
        rows.ensureCampaign(WORKSPACE, CAMPAIGN);

        // THEN
        verify(campaigns, never()).saveAndFlush(any(CampaignMessageCounter.class));
    }

    @Test
    void given_campaignRowCreatedConcurrently_when_ensureCampaign_then_noException() {
        // GIVEN
        when(transactions.getTransaction(any())).thenReturn(status);
        when(campaigns.saveAndFlush(any(CampaignMessageCounter.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        // WHEN
        assertThatNoException().isThrownBy(() -> rows.ensureCampaign(WORKSPACE, CAMPAIGN));

        // THEN
        verify(transactions).rollback(status);
    }
}
