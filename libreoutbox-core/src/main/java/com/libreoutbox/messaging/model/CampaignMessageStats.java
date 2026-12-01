// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.model;

/**
 * Delivery and engagement counts of one campaign's messages, for campaign reports, read from the
 * precomputed campaign counters.
 *
 * @param queued messages waiting for (or between) delivery attempts
 * @param sending always 0: messages being submitted are counted as queued
 * @param sent messages submitted to the provider
 * @param failed messages that failed permanently, including hard bounces at submission
 * @param suppressed messages skipped because of a suppression or missing consent
 * @param cancelled messages cancelled before sending
 * @param delivered messages the provider reported delivered (submitted messages for providers
 *     without delivery feedback)
 * @param opened distinct messages opened at least once (including privacy-proxy opens)
 * @param humanOpened distinct messages opened at least once by a person
 * @param clicked distinct messages with at least one tracked click
 * @param bounced distinct messages that hard-bounced
 * @param complained distinct messages reported as spam
 * @param unsubscribed distinct messages whose unsubscribe link was used
 */
public record CampaignMessageStats(
        long queued,
        long sending,
        long sent,
        long failed,
        long suppressed,
        long cancelled,
        long delivered,
        long opened,
        long humanOpened,
        long clicked,
        long bounced,
        long complained,
        long unsubscribed) {

    /** All messages of the campaign. */
    public long total() {
        return queued + sending + sent + failed + suppressed + cancelled;
    }
}
