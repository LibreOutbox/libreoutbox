// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contacts.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.contacts.model.ContactStatus;
import com.libreoutbox.contacts.model.SuppressionReason;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ContactStatusPolicyTest {

    @ParameterizedTest
    @CsvSource(
            nullValues = "NONE",
            value = {
                "false, NONE, ACTIVE",
                "true, NONE, UNSUBSCRIBED",
                "false, MANUAL, ACTIVE",
                "true, MANUAL, UNSUBSCRIBED",
                "false, HARD_BOUNCE, BOUNCED",
                "true, SOFT_BOUNCE, BOUNCED",
                "false, COMPLAINT, COMPLAINED",
                "true, COMPLAINT, COMPLAINED"
            })
    void given_optOutAndSuppression_when_statusFor_then_expectedStatus(
            boolean optedOut, SuppressionReason suppression, ContactStatus expected) {
        // WHEN
        ContactStatus status = ContactStatusPolicy.statusFor(optedOut, suppression);

        // THEN
        assertThat(status).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"COMPLAINT, true", "HARD_BOUNCE, false", "SOFT_BOUNCE, false", "MANUAL, false"})
    void given_reason_when_withdrawsConsent_then_onlyComplaints(
            SuppressionReason reason, boolean expected) {
        // WHEN
        boolean withdraws = ContactStatusPolicy.withdrawsConsent(reason);

        // THEN
        assertThat(withdraws).isEqualTo(expected);
    }
}
