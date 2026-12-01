// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.provider.api.OutboundDestinations;
import com.libreoutbox.provider.smtp.autoconfigure.SmtpProviderAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class SmtpProviderAutoConfigurationTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(SmtpProviderAutoConfiguration.class));

    @Test
    void given_destinationPolicy_when_contextStarts_then_providerIsRegisteredWithProperties() {
        // GIVEN
        var withPolicy =
                runner.withBean(OutboundDestinations.class, () -> host -> {})
                        .withPropertyValues(
                                "libreoutbox.providers.smtp.max-connections-per-provider=8");

        // WHEN
        // THEN
        withPolicy.run(context -> {
            assertThat(context).hasSingleBean(SmtpEmailProvider.class);
            assertThat(context.getBean(SmtpProviderProperties.class).maxConnectionsPerProvider())
                    .isEqualTo(8);
        });
    }

    @Test
    void given_noDestinationPolicy_when_contextStarts_then_startupFails() {
        // WHEN
        // THEN
        runner.run(context -> assertThat(context).hasFailed());
    }
}
