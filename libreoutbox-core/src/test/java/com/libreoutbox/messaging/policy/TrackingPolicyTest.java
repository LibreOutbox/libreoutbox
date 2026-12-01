// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.messaging.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.directory.WorkspaceTracking;
import com.libreoutbox.messaging.model.MessageOrigin;
import com.libreoutbox.messaging.model.TrackingMode;
import com.libreoutbox.messaging.model.TrackingOverride;
import com.libreoutbox.messaging.policy.TrackingPolicy.Decision;
import com.libreoutbox.messaging.policy.TrackingPolicy.InstanceSwitches;
import com.libreoutbox.providers.model.TrackingSource;
import com.libreoutbox.templates.model.TemplateCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class TrackingPolicyTest {
    private static final InstanceSwitches ALLOWED = new InstanceSwitches(true, true);

    @ParameterizedTest
    @CsvSource({
        "MARKETING, LIBREOUTBOX, LIBREOUTBOX, LIBREOUTBOX",
        "TRANSACTIONAL, LIBREOUTBOX, LIBREOUTBOX, NONE",
        "MARKETING, PROVIDER, PROVIDER, PROVIDER",
        "TRANSACTIONAL, PROVIDER, PROVIDER, NONE"
    })
    void given_defaults_when_decide_then_marketingTracksBothAndTransactionalOnlyOpens(
            TemplateCategory category,
            TrackingSource source,
            TrackingMode opens,
            TrackingMode clicks) {
        // WHEN
        Decision decision =
                TrackingPolicy.decide(
                        MessageOrigin.API,
                        category,
                        WorkspaceTracking.DEFAULTS,
                        TrackingOverride.NONE,
                        source,
                        ALLOWED);

        // THEN
        assertThat(decision).isEqualTo(new Decision(opens, clicks));
    }

    @ParameterizedTest
    @EnumSource(TemplateCategory.class)
    void given_testCopy_when_decide_then_nothingIsTrackedEvenWithOverride(
            TemplateCategory category) {
        // WHEN
        Decision decision =
                TrackingPolicy.decide(
                        MessageOrigin.TEST,
                        category,
                        WorkspaceTracking.DEFAULTS,
                        new TrackingOverride(true, true),
                        TrackingSource.LIBREOUTBOX,
                        ALLOWED);

        // THEN
        assertThat(decision).isEqualTo(Decision.NONE);
    }

    @Test
    void given_override_when_decide_then_overrideWinsAndMissingFieldsKeepDefaults() {
        // WHEN
        Decision decision =
                TrackingPolicy.decide(
                        MessageOrigin.API,
                        TemplateCategory.TRANSACTIONAL,
                        WorkspaceTracking.DEFAULTS,
                        new TrackingOverride(null, true),
                        TrackingSource.LIBREOUTBOX,
                        ALLOWED);

        // THEN
        assertThat(decision)
                .isEqualTo(new Decision(TrackingMode.LIBREOUTBOX, TrackingMode.LIBREOUTBOX));
    }

    @Test
    void given_workspaceTurnedTrackingOff_when_decide_then_nothingIsTracked() {
        // GIVEN
        WorkspaceTracking off = new WorkspaceTracking(false, false, false, false);

        // WHEN
        Decision decision =
                TrackingPolicy.decide(
                        MessageOrigin.CAMPAIGN,
                        TemplateCategory.MARKETING,
                        off,
                        TrackingOverride.NONE,
                        TrackingSource.PROVIDER,
                        ALLOWED);

        // THEN
        assertThat(decision).isEqualTo(Decision.NONE);
    }

    @ParameterizedTest
    @CsvSource({"LIBREOUTBOX, NONE, NONE", "PROVIDER, PROVIDER, PROVIDER"})
    void given_instanceDisabledLibreOutboxTracking_when_decide_then_onlyProviderTrackingRemains(
            TrackingSource source, TrackingMode opens, TrackingMode clicks) {
        // WHEN
        Decision decision =
                TrackingPolicy.decide(
                        MessageOrigin.SEQUENCE,
                        TemplateCategory.MARKETING,
                        WorkspaceTracking.DEFAULTS,
                        TrackingOverride.NONE,
                        source,
                        new InstanceSwitches(false, false));

        // THEN
        assertThat(decision).isEqualTo(new Decision(opens, clicks));
    }
}
