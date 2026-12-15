// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class AwsSesAccessDeniedTest {
    private static final String PREFIX =
            "User `arn:aws:iam::123456789012:user/libreoutbox-sender' is not authorized to perform"
                    + " `ses:SendEmail' on resource `arn:aws:ses:eu-central-1:123456789012:";

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "identity/example.com'|sender identity",
                "identity/Hello@Example.com'|sender identity",
                "identity/friend@other.org'|likely the recipient",
                "configuration-set/outbox'|configuration set",
                "template/welcome'|credentials and IAM permissions"
            })
    void given_deniedResource_when_explain_then_namesItsKindWithoutTheArn(
            String resource, String expected) {
        // WHEN
        String explanation = AwsSesAccessDenied.explain(PREFIX + resource, "hello@example.com");

        // THEN
        assertThat(explanation)
                .contains(expected)
                .doesNotContain("example.com", "other.org", "123456789012", "libreoutbox-sender");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "User `arn:aws:iam::123456789012:user/x' is not authorized to perform"
                        + " `ses:ApplyTrackingConfigurationOverrides' on resource `*'",
                "User: arn:aws:iam::123456789012:user/x is not authorized to perform:"
                        + " ses:ApplyTrackingConfigurationOverrides"
            })
    void given_trackingOverrideDenied_when_explain_then_asksForTheTrackingPermission(
            String message) {
        // WHEN
        String explanation = AwsSesAccessDenied.explain(message, "hello@example.com");

        // THEN
        assertThat(explanation).contains("ses:ApplyTrackingConfigurationOverrides");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"The security token included in the request is invalid."})
    void given_noResourceInMessage_when_explain_then_generalHint(String message) {
        // WHEN
        String explanation = AwsSesAccessDenied.explain(message, "hello@example.com");

        // THEN
        assertThat(explanation).isEqualTo(AwsSesAccessDenied.DEFAULT);
    }
}
