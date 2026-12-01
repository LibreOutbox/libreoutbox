// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.messaging.model.CounterDelta;
import com.libreoutbox.messaging.model.CounterMetric;
import com.libreoutbox.messaging.repository.CampaignCounterRepository;
import com.libreoutbox.messaging.repository.MessageCounterRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Precomputed message statistics: instead of counting messages and events for every report,
 * increments are accumulated per transaction and written once per key right before commit, so a
 * batch of a thousand sends costs one update per counter row. Daily counters exist per workspace
 * and UTC day; campaign counters per campaign.
 */
@Component
public class MessageCounters {
    /**
     * The metrics daily counters store. Others (accepted, suppressed, ...) exist only per campaign;
     * counting them daily wrote a no-op update of the workspace's single daily row in every
     * accepting transaction, serializing all sends of a workspace on that row's lock until commit.
     */
    static final Set<CounterMetric> DAILY_METRICS =
            Collections.unmodifiableSet(
                    EnumSet.of(
                            CounterMetric.SENT,
                            CounterMetric.DELIVERED,
                            CounterMetric.OPENED,
                            CounterMetric.CLICKED,
                            CounterMetric.BOUNCED,
                            CounterMetric.FAILED,
                            CounterMetric.COMPLAINED,
                            CounterMetric.UNSUBSCRIBED));

    private final MessageCounterRepository daily;
    private final CampaignCounterRepository campaigns;
    private final CounterRows rows;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public MessageCounters(
            MessageCounterRepository daily,
            CampaignCounterRepository campaigns,
            CounterRows rows,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.daily = daily;
        this.campaigns = campaigns;
        this.rows = rows;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    private record DailyKey(UUID workspaceId, LocalDate day) {}

    private record CampaignKey(UUID workspaceId, UUID campaignId) {}

    /** The increments of the current transaction. */
    private static final class Buffer {
        private final Map<DailyKey, CounterDelta> daily = new LinkedHashMap<>();
        private final Map<CampaignKey, CounterDelta> campaigns = new LinkedHashMap<>();
    }

    /** Counts one message of the workspace (and campaign, when set) with the metric, today. */
    public void count(UUID workspaceId, UUID campaignId, CounterMetric metric) {
        add(workspaceId, campaignId, metric, 1);
    }

    /** Adds to the metric of the workspace (and campaign, when set), today. */
    public void add(UUID workspaceId, UUID campaignId, CounterMetric metric, long amount) {
        if (amount == 0) {
            return;
        }

        Buffer buffer = buffer();

        if (DAILY_METRICS.contains(metric)) {
            LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
            buffer.daily
                    .computeIfAbsent(new DailyKey(workspaceId, today), key -> new CounterDelta())
                    .add(metric, amount);
        }

        if (campaignId != null) {
            buffer.campaigns
                    .computeIfAbsent(
                            new CampaignKey(workspaceId, campaignId), key -> new CounterDelta())
                    .add(metric, amount);
        }

        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            transaction.executeWithoutResult(status -> write(buffer));
        }
    }

    private Buffer buffer() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return new Buffer();
        }

        Buffer buffer = (Buffer) TransactionSynchronizationManager.getResource(this);

        if (buffer == null) {
            Buffer created = new Buffer();
            TransactionSynchronizationManager.bindResource(this, created);
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void beforeCommit(boolean readOnly) {
                            write(created);
                        }

                        @Override
                        public void afterCompletion(int status) {
                            TransactionSynchronizationManager.unbindResourceIfPossible(
                                    MessageCounters.this);
                        }
                    });
            buffer = created;
        }

        return buffer;
    }

    private void write(Buffer buffer) {
        buffer.daily.forEach((key, delta) -> {
            if (!delta.isEmpty() && incrementDaily(key, delta) == 0) {
                rows.ensureDaily(key.workspaceId(), key.day());
                incrementDaily(key, delta);
            }
        });
        buffer.campaigns.forEach((key, delta) -> {
            if (!delta.isEmpty() && incrementCampaign(key, delta) == 0) {
                rows.ensureCampaign(key.workspaceId(), key.campaignId());
                incrementCampaign(key, delta);
            }
        });
        buffer.daily.clear();
        buffer.campaigns.clear();
    }

    private int incrementDaily(DailyKey key, CounterDelta delta) {
        return daily.increment(
                key.workspaceId(),
                key.day(),
                delta.get(CounterMetric.SENT),
                delta.get(CounterMetric.DELIVERED),
                delta.get(CounterMetric.OPENED),
                delta.get(CounterMetric.CLICKED),
                delta.get(CounterMetric.BOUNCED),
                delta.get(CounterMetric.FAILED),
                delta.get(CounterMetric.COMPLAINED),
                delta.get(CounterMetric.UNSUBSCRIBED));
    }

    private int incrementCampaign(CampaignKey key, CounterDelta delta) {
        return campaigns.increment(
                key.campaignId(),
                key.workspaceId(),
                delta.get(CounterMetric.ACCEPTED),
                delta.get(CounterMetric.SENT),
                delta.get(CounterMetric.FAILED),
                delta.get(CounterMetric.SUPPRESSED),
                delta.get(CounterMetric.CANCELLED),
                delta.get(CounterMetric.DELIVERED),
                delta.get(CounterMetric.OPENED),
                delta.get(CounterMetric.HUMAN_OPENED),
                delta.get(CounterMetric.CLICKED),
                delta.get(CounterMetric.BOUNCED),
                delta.get(CounterMetric.COMPLAINED),
                delta.get(CounterMetric.UNSUBSCRIBED));
    }
}
