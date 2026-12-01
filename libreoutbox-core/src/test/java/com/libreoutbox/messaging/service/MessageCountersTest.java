// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static com.libreoutbox.messaging.service.MessagingFixtures.WORKSPACE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.repository.CampaignCounterRepository;
import com.libreoutbox.messaging.repository.MessageCounterRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.transaction.PlatformTransactionManager;

class MessageCountersTest {
    private static final Instant NOW = Instant.parse("2026-11-29T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);
    private static final UUID CAMPAIGN = UUID.fromString("018f0000-0000-7000-8000-0000000000c1");

    private final MessageCounterRepository daily = mock(MessageCounterRepository.class);
    private final CampaignCounterRepository campaigns = mock(CampaignCounterRepository.class);
    private final MessageCounters counters =
            new MessageCounters(
                    daily,
                    campaigns,
                    mock(CounterRows.class),
                    Clock.fixed(NOW, ZoneOffset.UTC),
                    mock(PlatformTransactionManager.class));

    @ParameterizedTest
    @EnumSource(
            value = CounterMetric.class,
            names = {"ACCEPTED", "SUPPRESSED", "CANCELLED", "HUMAN_OPENED"})
    void given_campaignOnlyMetric_when_count_then_dailyRowNotWritten(CounterMetric metric) {
        // GIVEN
        when(campaigns.increment(
                        any(), any(), anyLong(), anyLong(), anyLong(), anyLong(), anyLong(),
                        anyLong(), anyLong(), anyLong(), anyLong(), anyLong(), anyLong(),
                        anyLong()))
                .thenReturn(1);

        // WHEN
        counters.count(WORKSPACE, CAMPAIGN, metric);

        // THEN
        verify(daily, never())
                .increment(
                        any(), any(), anyLong(), anyLong(), anyLong(), anyLong(), anyLong(),
                        anyLong(), anyLong(), anyLong());
    }

    @Test
    void given_dailyMetric_when_count_then_dailyRowIncremented() {
        // GIVEN
        when(daily.increment(
                        any(), any(), anyLong(), anyLong(), anyLong(), anyLong(), anyLong(),
                        anyLong(), anyLong(), anyLong()))
                .thenReturn(1);

        // WHEN
        counters.count(WORKSPACE, null, CounterMetric.SENT);

        // THEN
        verify(daily)
                .increment(
                        eq(WORKSPACE),
                        eq(TODAY),
                        eq(1L),
                        eq(0L),
                        eq(0L),
                        eq(0L),
                        eq(0L),
                        eq(0L),
                        eq(0L),
                        eq(0L));
    }
}
