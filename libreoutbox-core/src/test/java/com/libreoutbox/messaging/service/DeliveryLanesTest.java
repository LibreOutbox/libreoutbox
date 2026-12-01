// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import static com.libreoutbox.messaging.service.MessagingFixtures.WORKSPACE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.common.config.TestProperties;
import com.libreoutbox.messaging.entity.DeliveryLane;
import com.libreoutbox.messaging.repository.DeliveryLaneRepository;
import com.libreoutbox.providers.model.ProviderRoute;
import com.libreoutbox.providers.model.TrackingSource;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

class DeliveryLanesTest {
    private static final Instant NOW = Instant.parse("2026-11-29T10:00:00Z");
    private static final UUID PROVIDER = UUID.fromString("018f0000-0000-7000-8000-0000000000a1");

    private final DeliveryLaneRepository repository = mock(DeliveryLaneRepository.class);
    private final DeliveryLanes lanes =
            new DeliveryLanes(
                    repository,
                    Clock.fixed(NOW, ZoneOffset.UTC),
                    mock(PlatformTransactionManager.class),
                    TestProperties.defaults());

    @Test
    void given_busyLaneSeenBefore_when_wake_then_onlyTheConditionalUpdateRuns() {
        // GIVEN
        ProviderRoute route = new ProviderRoute(PROVIDER, "SMTP", 100, TrackingSource.LIBREOUTBOX);
        when(repository.existsById(PROVIDER)).thenReturn(true);
        lanes.wake(WORKSPACE, route, NOW);

        // WHEN
        lanes.wake(WORKSPACE, route, NOW);
        lanes.wake(WORKSPACE, route, NOW);

        // THEN
        verify(repository, times(3)).wake(PROVIDER, NOW);
        verify(repository, times(1)).existsById(PROVIDER);
        verify(repository, times(1)).changeRate(PROVIDER, 100);
    }

    @Test
    void given_changedRate_when_wake_then_rateAppliedAgain() {
        // GIVEN
        when(repository.existsById(PROVIDER)).thenReturn(true);
        lanes.wake(
                WORKSPACE,
                new ProviderRoute(PROVIDER, "SMTP", 100, TrackingSource.LIBREOUTBOX),
                NOW);

        // WHEN
        lanes.wake(
                WORKSPACE,
                new ProviderRoute(PROVIDER, "SMTP", 200, TrackingSource.LIBREOUTBOX),
                NOW);

        // THEN
        verify(repository).changeRate(PROVIDER, 200);
    }

    @Test
    void given_unknownProvider_when_wake_then_laneCreated() {
        // GIVEN
        when(repository.existsById(PROVIDER)).thenReturn(false);

        // WHEN
        lanes.wake(
                WORKSPACE,
                new ProviderRoute(PROVIDER, "SMTP", null, TrackingSource.LIBREOUTBOX),
                NOW);

        // THEN
        verify(repository).saveAndFlush(any(DeliveryLane.class));
        verify(repository, never()).changeRate(any(), anyInt());
    }
}
