// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.service;

import com.libreoutbox.contacts.service.ContactService;
import com.libreoutbox.messaging.api.dto.StatsDayResponse;
import com.libreoutbox.messaging.api.dto.StatsOverviewResponse;
import com.libreoutbox.messaging.api.dto.StatsTotalsResponse;
import com.libreoutbox.messaging.entity.CampaignMessageCounter;
import com.libreoutbox.messaging.entity.MessageDailyCounter;
import com.libreoutbox.messaging.model.CampaignMessageStats;
import com.libreoutbox.messaging.repository.CampaignCounterRepository;
import com.libreoutbox.messaging.repository.MessageCounterRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sending statistics read from the precomputed counters (at most one row per day, one per
 * campaign), so dashboards and reports cost the same for ten messages or ten million. Counts are
 * distinct messages; they survive content retention and contact erasure.
 */
@Service
public class MessageStatsService {
    private final MessageCounterRepository daily;
    private final CampaignCounterRepository campaigns;
    private final ContactService contacts;
    private final ObjectProvider<ActiveSequenceCount> activeSequences;
    private final Clock clock;

    public MessageStatsService(
            MessageCounterRepository daily,
            CampaignCounterRepository campaigns,
            ContactService contacts,
            ObjectProvider<ActiveSequenceCount> activeSequences,
            Clock clock) {
        this.daily = daily;
        this.campaigns = campaigns;
        this.contacts = contacts;
        this.activeSequences = activeSequences;
        this.clock = clock;
    }

    /** Totals and a daily series of the last {@code days} UTC days, including today. */
    @Transactional(readOnly = true)
    public StatsOverviewResponse overview(UUID workspaceId, int days) {
        LocalDate first = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).minusDays(days - 1L);
        List<MessageDailyCounter> rows =
                daily.findByKeyWorkspaceIdAndKeyDayGreaterThanEqualOrderByKeyDayAsc(
                        workspaceId, first);

        return new StatsOverviewResponse(
                new StatsTotalsResponse(
                        sum(rows, MessageDailyCounter::getSent),
                        sum(rows, MessageDailyCounter::getDelivered),
                        sum(rows, MessageDailyCounter::getOpened),
                        sum(rows, MessageDailyCounter::getClicked),
                        sum(rows, MessageDailyCounter::getBounced),
                        sum(rows, MessageDailyCounter::getFailed)),
                contacts.count(workspaceId),
                activeSequences.getIfAvailable(() -> workspace -> 0L).activeSequences(workspaceId),
                series(rows, first, days));
    }

    /** Delivery and engagement counts of a campaign's messages, for campaign reports. */
    @Transactional(readOnly = true)
    public CampaignMessageStats campaignStats(UUID workspaceId, UUID campaignId) {
        return campaigns
                .findByCampaignIdAndWorkspaceId(campaignId, workspaceId)
                .map(MessageStatsService::toStats)
                .orElse(new CampaignMessageStats(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));
    }

    private static CampaignMessageStats toStats(CampaignMessageCounter counter) {
        long finished =
                counter.getSent()
                        + counter.getFailed()
                        + counter.getSuppressed()
                        + counter.getCancelled();

        return new CampaignMessageStats(
                Math.max(0, counter.getAccepted() - finished),
                0,
                counter.getSent(),
                counter.getFailed(),
                counter.getSuppressed(),
                counter.getCancelled(),
                counter.getDelivered(),
                counter.getOpened(),
                counter.getHumanOpened(),
                counter.getClicked(),
                counter.getBounced(),
                counter.getComplained(),
                counter.getUnsubscribed());
    }

    private static List<StatsDayResponse> series(
            List<MessageDailyCounter> rows, LocalDate first, int days) {
        Map<LocalDate, MessageDailyCounter> byDay =
                rows.stream()
                        .collect(Collectors.toMap(row -> row.getKey().day(), Function.identity()));
        List<StatsDayResponse> series = new ArrayList<>(days);

        for (int offset = 0; offset < days; offset++) {
            LocalDate date = first.plusDays(offset);
            MessageDailyCounter row = byDay.get(date);
            series.add(
                    row == null
                            ? new StatsDayResponse(date, 0, 0, 0)
                            : new StatsDayResponse(
                                    date, row.getSent(), row.getOpened(), row.getClicked()));
        }

        return series;
    }

    private static long sum(
            List<MessageDailyCounter> rows, ToLongFunction<MessageDailyCounter> metric) {
        return rows.stream().mapToLong(metric).sum();
    }
}
