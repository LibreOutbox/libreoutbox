// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.smtp.autoconfigure;

import com.libreoutbox.provider.api.OutboundDestinations;
import com.libreoutbox.provider.smtp.SmtpEmailProvider;
import com.libreoutbox.provider.smtp.SmtpProviderProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Registers the SMTP provider when this module is on the classpath. The host application must
 * supply its {@link OutboundDestinations} policy (LibreOutbox core does), so user-configured SMTP
 * hosts are always checked.
 */
@AutoConfiguration
@EnableConfigurationProperties(SmtpProviderProperties.class)
public class SmtpProviderAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    SmtpEmailProvider libreOutboxSmtpEmailProvider(
            OutboundDestinations destinations, SmtpProviderProperties properties) {
        return new SmtpEmailProvider(destinations, properties);
    }
}
