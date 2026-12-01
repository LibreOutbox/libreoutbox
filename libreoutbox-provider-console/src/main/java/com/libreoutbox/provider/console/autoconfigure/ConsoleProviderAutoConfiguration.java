// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.console.autoconfigure;

import com.libreoutbox.provider.console.ConsoleEmailProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Registers the console provider only when {@code libreoutbox.providers.console.enabled=true}: it
 * never sends email, so production servers must not offer it.
 */
@AutoConfiguration
@ConditionalOnProperty(
        prefix = "libreoutbox.providers.console",
        name = "enabled",
        havingValue = "true")
public class ConsoleProviderAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    ConsoleEmailProvider libreOutboxConsoleEmailProvider() {
        return new ConsoleEmailProvider();
    }
}
