// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.libreoutbox.campaigns.model.CampaignRef;
import com.libreoutbox.common.config.LibreOutboxProperties;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;

class CampaignDispatcherTest {
    private final CampaignClaimer claimer = mock(CampaignClaimer.class);
    private final CampaignRunner runner = mock(CampaignRunner.class);

    @Test
    void given_failingCampaign_when_dispatchOnce_then_othersRunAndEveryClaimIsReleased() {
        // GIVEN
        CampaignRef failing = ref();
        CampaignRef healthy = ref();
        when(claimer.claim()).thenReturn(List.of(failing, healthy));
        doThrow(new IllegalStateException("boom")).when(runner).run(failing);

        // WHEN
        int claimed = dispatcher(true).dispatchOnce();

        // THEN
        assertThat(claimed).isEqualTo(2);
        verify(runner).run(healthy);
        verify(claimer).release(failing);
        verify(claimer).release(healthy);
    }

    @Test
    void given_deliveryDisabled_when_poll_then_nothingIsClaimed() {
        // GIVEN
        CampaignDispatcher dispatcher = dispatcher(false);

        // WHEN
        dispatcher.poll();

        // THEN
        verify(claimer, never()).claim();
    }

    @Test
    void given_claimFailure_when_poll_then_exceptionIsSwallowed() {
        // GIVEN
        when(claimer.claim()).thenThrow(new IllegalStateException("database down"));
        CampaignDispatcher dispatcher = dispatcher(true);

        // WHEN
        dispatcher.poll();

        // THEN
        verify(claimer).claim();
    }

    private CampaignDispatcher dispatcher(boolean enabled) {
        LibreOutboxProperties properties =
                mock(LibreOutboxProperties.class, Answers.RETURNS_DEEP_STUBS);
        when(properties.delivery().enabled()).thenReturn(enabled);

        return new CampaignDispatcher(claimer, runner, properties);
    }

    private static CampaignRef ref() {
        Instant now = Instant.now();

        return new CampaignRef(UUID.randomUUID(), UUID.randomUUID(), now, now);
    }
}
