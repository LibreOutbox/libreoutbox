// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.console;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.provider.console.autoconfigure.ConsoleProviderAutoConfiguration;
import com.libreoutbox.provider.testkit.EmailProviderContractTest;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ConsoleProviderContractTest extends EmailProviderContractTest {
    private final ConsoleEmailProvider provider = new ConsoleEmailProvider();

    @Override
    protected EmailProvider provider() {
        return provider;
    }

    @Override
    protected EmailConnection connection() {
        return new EmailConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "CONSOLE",
                "hello@example.org",
                null,
                null,
                Map.of(),
                Map.of());
    }

    @Override
    protected Optional<EmailConnection> givenTemporaryFailure() {
        return Optional.empty();
    }

    @Override
    protected int receivedCount() {
        return (int) provider.sentCount();
    }

    @Test
    void given_email_when_send_then_onlyDomainAndLengthAreLogged(CapturedOutput output) {
        // GIVEN
        OutboundEmail email =
                OutboundEmail.from(
                        connection(),
                        "ref-9",
                        "ada@example.com",
                        "Secret plans",
                        "<p>x</p>",
                        null,
                        Map.of());

        // WHEN
        List<SendResult> results = provider.send(connection(), List.of(email));

        // THEN
        assertThat(results.get(0)).isInstanceOf(SendResult.Accepted.class);
        assertThat(output).contains("example.com", "ref-9").doesNotContain("ada@", "Secret plans");
        assertThat(provider.descriptor().developmentOnly()).isTrue();
    }

    @Test
    void given_enabledFlag_when_contextStarts_then_providerRegisteredOnlyWhenEnabled() {
        // GIVEN
        var runner =
                new ApplicationContextRunner()
                        .withConfiguration(
                                AutoConfigurations.of(ConsoleProviderAutoConfiguration.class));

        // WHEN
        // THEN
        runner.run(context -> assertThat(context).doesNotHaveBean(ConsoleEmailProvider.class));
        runner.withPropertyValues("libreoutbox.providers.console.enabled=true")
                .run(context -> assertThat(context).hasSingleBean(ConsoleEmailProvider.class));
    }
}
