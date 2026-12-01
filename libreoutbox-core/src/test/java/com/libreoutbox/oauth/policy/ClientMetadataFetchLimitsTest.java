// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.oauth.OAuthTestProperties;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Test settings: cooldown one minute, three fetches per host and two per user and hour. */
class ClientMetadataFetchLimitsTest {
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-11-28T10:00:30Z"), ZoneOffset.UTC);

    private final ClientMetadataFetchLimits limits =
            new ClientMetadataFetchLimits(OAuthTestProperties.defaults(), CLOCK);

    @Test
    void given_documentFetchedOnce_when_fetchedAgainWithinCooldown_then_refused() {
        // GIVEN
        String document = "https://a.example.com/client.json";
        limits.tryAcquire(document, UUID.randomUUID());

        // WHEN
        boolean again = limits.tryAcquire(document, UUID.randomUUID());

        // THEN
        assertThat(again).isFalse();
    }

    @Test
    void given_manyDocumentsOnOneHost_when_fetched_then_hostBudgetApplies() {
        // GIVEN
        // WHEN
        boolean first = limits.tryAcquire("https://b.example.com/1", UUID.randomUUID());
        boolean second = limits.tryAcquire("https://B.example.com/2", UUID.randomUUID());
        boolean third = limits.tryAcquire("https://b.example.com/3", UUID.randomUUID());
        boolean fourth = limits.tryAcquire("https://b.example.com/4", UUID.randomUUID());
        boolean otherHost = limits.tryAcquire("https://c.example.com/1", UUID.randomUUID());

        // THEN
        assertThat(first).isTrue();
        assertThat(second).isTrue();
        assertThat(third).isTrue();
        assertThat(fourth).isFalse();
        assertThat(otherHost).isTrue();
    }

    @Test
    void given_oneUser_when_fetchingManyDocuments_then_userBudgetApplies() {
        // GIVEN
        UUID user = UUID.randomUUID();

        // WHEN
        boolean first = limits.tryAcquire("https://d.example.com/1", user);
        boolean second = limits.tryAcquire("https://e.example.com/1", user);
        boolean third = limits.tryAcquire("https://f.example.com/1", user);

        // THEN
        assertThat(first).isTrue();
        assertThat(second).isTrue();
        assertThat(third).isFalse();
    }
}
