// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.crypto.LocalKeyEncryptionProvider;
import com.libreoutbox.oauth.config.OAuthEndpoints;
import com.libreoutbox.oauth.service.AccessTokenService;
import com.libreoutbox.oauth.service.EmbeddedAccessTokenResolver;
import com.libreoutbox.oauth.service.GrantService;
import com.libreoutbox.spi.crypto.KeyEncryptionProvider;
import com.libreoutbox.spi.oauth.AccessTokenResolver;
import com.libreoutbox.spi.providers.ProviderTypePolicy;
import com.libreoutbox.spi.usage.UsageGate;
import com.libreoutbox.spi.workspaces.WorkspaceCreationPolicy;
import com.libreoutbox.workspaces.policy.AllowAllWorkspaceCreationPolicy;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Entry point of LibreOutbox core. Registers every feature and the default implementation of each
 * extension SPI; an application (such as a private hosted edition) replaces a default by declaring
 * its own bean of the SPI type.
 *
 * <p>{@code @AutoConfigurationPackage} adds {@code com.libreoutbox} to the packages scanned for JPA
 * entities and Spring Data repositories without overriding the host application's own packages.
 */
@AutoConfiguration
@AutoConfigurationPackage(basePackages = "com.libreoutbox")
@ComponentScan(
        basePackages = "com.libreoutbox",
        excludeFilters =
                @ComponentScan.Filter(
                        type = FilterType.REGEX,
                        pattern = "com\\.libreoutbox\\.(autoconfigure|server|provider)\\..*"))
@EnableConfigurationProperties(LibreOutboxProperties.class)
@ConfigurationPropertiesScan(basePackages = "com.libreoutbox")
@EnableMethodSecurity
@EnableScheduling
@EnableTransactionManagement
@Import({
    SecurityConfiguration.class,
    DatabaseConfiguration.class,
    LiquibaseConfiguration.class,
    OpenApiConfiguration.class,
    ObservabilityConfiguration.class,
    QuartzConfiguration.class,
    WebConfiguration.class
})
public class LibreOutboxAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    KeyEncryptionProvider libreOutboxKeyEncryptionProvider(LibreOutboxProperties properties) {
        return new LocalKeyEncryptionProvider(properties.encryption().keys());
    }

    @Bean
    @ConditionalOnMissingBean
    WorkspaceCreationPolicy libreOutboxWorkspaceCreationPolicy() {
        return new AllowAllWorkspaceCreationPolicy();
    }

    @Bean
    @ConditionalOnMissingBean
    UsageGate libreOutboxUsageGate() {
        return new UnlimitedUsageGate();
    }

    /**
     * Validates OAuth access tokens on the MCP endpoint with the embedded authorization server. A
     * private edition with its own authorization server declares its own resolver.
     */
    @Bean
    @ConditionalOnMissingBean
    AccessTokenResolver libreOutboxAccessTokenResolver(
            AccessTokenService accessTokens, GrantService grants, OAuthEndpoints endpoints) {
        return new EmbeddedAccessTokenResolver(accessTokens, grants, endpoints);
    }

    @Bean
    @ConditionalOnMissingBean
    ProviderTypePolicy libreOutboxProviderTypePolicy() {
        return (workspaceId, providerType) -> true;
    }
}
