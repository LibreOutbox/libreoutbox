// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.campaigns.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.libreoutbox.campaigns.model.CampaignAction;
import com.libreoutbox.campaigns.model.CampaignPauseReason;
import com.libreoutbox.campaigns.model.CampaignStatus;
import com.libreoutbox.campaigns.model.Guardrails;
import com.libreoutbox.campaigns.model.RecipientSkipReason;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.messaging.model.MessageRejectedException.Reason;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

class CampaignPoliciesTest {
    private static final Set<String> ALLOWED =
            Set.of(
                    "EDIT:DRAFT",
                    "EDIT:SCHEDULED",
                    "DELETE:DRAFT",
                    "LAUNCH:DRAFT",
                    "PAUSE:SENDING",
                    "RESUME:PAUSED",
                    "CANCEL:SCHEDULED",
                    "CANCEL:SENDING",
                    "CANCEL:PAUSED");

    static Stream<Arguments> everyTransition() {
        List<Arguments> arguments = new ArrayList<>();

        for (CampaignAction action : CampaignAction.values()) {
            for (CampaignStatus status : CampaignStatus.values()) {
                arguments.add(
                        Arguments.of(action, status, ALLOWED.contains(action + ":" + status)));
            }
        }

        return arguments.stream();
    }

    @ParameterizedTest
    @MethodSource("everyTransition")
    void given_statusAndAction_when_require_then_onlyAllowedTransitionsPass(
            CampaignAction action, CampaignStatus status, boolean allowed) {
        // GIVEN
        // WHEN
        boolean result = CampaignLifecyclePolicy.allows(status, action);

        // THEN
        assertThat(result).isEqualTo(allowed);

        if (allowed) {
            assertThatCode(() -> CampaignLifecyclePolicy.require(status, action))
                    .doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> CampaignLifecyclePolicy.require(status, action))
                    .isInstanceOfSatisfying(
                            ApiException.class,
                            exception ->
                                    assertThat(exception.code()).isEqualTo(ErrorCode.CONFLICT));
        }
    }

    @ParameterizedTest
    @CsvSource({
        "99, 50, 0, ''",
        "0, 0, 0, ''",
        "100, 5, 0, ''",
        "100, 6, 0, BOUNCE_RATE",
        "1000, 3, 3, ''",
        "1000, 3, 4, COMPLAINT_RATE",
        "1000, 60, 4, BOUNCE_RATE"
    })
    void given_counts_when_breach_then_pausesOnlyAboveThresholdsAfterMinimum(
            long submitted, long bounced, long complained, String expected) {
        // GIVEN
        Guardrails guardrails = new Guardrails(0.05, 0.003, 100);

        // WHEN
        Optional<CampaignPauseReason> breach =
                CampaignGuardrailPolicy.breach(submitted, bounced, complained, guardrails);

        // THEN
        assertThat(breach.map(Enum::name).orElse("")).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "60, 0, 200, 60",
        "60, 59, 200, 1",
        "60, 60, 200, 0",
        "60, 70, 200, 0",
        "600, 0, 200, 200"
    })
    void given_window_when_budget_then_limitedByRateAndBatch(
            int max, long queued, int batch, int expected) {
        // GIVEN
        // WHEN
        int budget = CampaignPacingPolicy.budget(max, queued, batch);

        // THEN
        assertThat(budget).isEqualTo(expected);
    }

    @Test
    void given_zeroDenominators_when_rates_then_nullAndRounded() {
        // GIVEN
        // WHEN
        var empty = CampaignRatesPolicy.rates(0, 0, 0, 0, 0, 0, 0);
        var counted = CampaignRatesPolicy.rates(3, 3, 1, 0, 2, 1, 0);

        // THEN
        assertThat(empty.deliveredPerSubmitted()).isNull();
        assertThat(empty.clickedPerOpened()).isNull();
        assertThat(counted.bouncedPerSubmitted()).isEqualTo(0.3333);
        assertThat(counted.clickedPerOpened()).isEqualTo(0.5);
        assertThat(counted.unsubscribedPerDelivered()).isZero();
    }

    @ParameterizedTest
    @EnumSource(Reason.class)
    void given_rejectionReason_when_classified_then_campaignWideReasonsPauseOthersSkip(
            Reason reason) {
        // GIVEN
        Set<Reason> campaignWide =
                Set.of(
                        Reason.TEMPLATE_UNAVAILABLE,
                        Reason.PROVIDER_UNAVAILABLE,
                        Reason.USAGE_LIMIT_REACHED);

        // WHEN
        Optional<CampaignPauseReason> pause = DispatchRejectionPolicy.pauseReason(reason);
        RecipientSkipReason skip = DispatchRejectionPolicy.skipReason(reason);

        // THEN
        assertThat(pause.isPresent()).isEqualTo(campaignWide.contains(reason));
        pause.ifPresent(value -> assertThat(value.name()).isEqualTo(reason.name()));
        assertThat(skip).isNotNull();
    }
}
