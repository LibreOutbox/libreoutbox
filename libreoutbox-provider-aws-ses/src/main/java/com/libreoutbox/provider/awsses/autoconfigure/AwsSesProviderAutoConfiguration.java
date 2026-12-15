// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses.autoconfigure;

import com.libreoutbox.provider.api.OutboundDestinations;
import com.libreoutbox.provider.awsses.AwsSesEmailProvider;
import com.libreoutbox.provider.awsses.AwsSesProviderProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@EnableConfigurationProperties(AwsSesProviderProperties.class)
public class AwsSesProviderAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    AwsSesEmailProvider libreOutboxAwsSesEmailProvider(
            AwsSesProviderProperties properties, OutboundDestinations destinations) {
        return new AwsSesEmailProvider(properties, destinations);
    }
}
