// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.brevo.autoconfigure;

import com.libreoutbox.provider.brevo.BrevoApiFactory;
import com.libreoutbox.provider.brevo.BrevoEmailProvider;
import com.libreoutbox.provider.brevo.BrevoProviderProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/** Registers the Brevo provider when this module is on the classpath. */
@AutoConfiguration
@EnableConfigurationProperties(BrevoProviderProperties.class)
public class BrevoProviderAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    BrevoEmailProvider libreOutboxBrevoEmailProvider(BrevoProviderProperties properties) {
        return new BrevoEmailProvider(BrevoApiFactory.create(properties), properties.concurrency());
    }
}
