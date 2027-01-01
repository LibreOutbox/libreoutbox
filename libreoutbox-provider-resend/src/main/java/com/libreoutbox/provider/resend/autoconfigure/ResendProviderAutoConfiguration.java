// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.resend.autoconfigure;

import com.libreoutbox.provider.resend.ResendApiFactory;
import com.libreoutbox.provider.resend.ResendEmailProvider;
import com.libreoutbox.provider.resend.ResendProviderProperties;
import java.time.Clock;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/** Registers the Resend provider when this module is on the classpath. */
@AutoConfiguration
@EnableConfigurationProperties(ResendProviderProperties.class)
public class ResendProviderAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    ResendEmailProvider libreOutboxResendEmailProvider(ResendProviderProperties properties) {
        return new ResendEmailProvider(
                ResendApiFactory.create(properties), properties.concurrency(), Clock.systemUTC());
    }
}
