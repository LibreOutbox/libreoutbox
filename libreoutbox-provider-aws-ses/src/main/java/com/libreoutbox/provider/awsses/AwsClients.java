// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.awsses;

import com.libreoutbox.provider.api.EmailConnection;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import software.amazon.awssdk.auth.credentials.AnonymousCredentialsProvider;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.http.SdkHttpClient;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.retries.StandardRetryStrategy;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sns.SnsClient;

/**
 * One pool and a bounded set of regional clients. Credentials belong only to individual requests.
 */
final class AwsClients implements AutoCloseable {
    private static final int SPARE_CONNECTIONS = 2;
    private final Map<String, SesV2Client> clients = new ConcurrentHashMap<>();
    private final SdkHttpClient http;
    private final ClientOverrideConfiguration config;

    AwsClients(AwsSesProviderProperties properties) {
        this(
                properties,
                Apache5HttpClient.builder()
                        .connectionTimeout(Duration.ofSeconds(properties.connectTimeoutSeconds()))
                        .socketTimeout(Duration.ofSeconds(properties.requestTimeoutSeconds()))
                        .connectionAcquisitionTimeout(
                                Duration.ofSeconds(properties.requestTimeoutSeconds()))
                        // Spare connections keep subscription confirmations, which do not
                        // take a send slot, from waiting behind a busy node.
                        .maxConnections(properties.concurrency() + SPARE_CONNECTIONS)
                        .build());
    }

    AwsClients(AwsSesProviderProperties properties, SdkHttpClient http) {
        this.http = http;

        Duration timeout = Duration.ofSeconds(properties.requestTimeoutSeconds());
        config =
                ClientOverrideConfiguration.builder()
                        .apiCallTimeout(timeout)
                        .retryStrategy(StandardRetryStrategy.builder().maxAttempts(1).build())
                        .build();
    }

    static StaticCredentialsProvider credentials(EmailConnection connection) {
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(
                        connection.secret(AwsSesSettings.KEY),
                        connection.secret(AwsSesSettings.SECRET)));
    }

    SesV2Client ses(String region) {
        if (!AwsSesSettings.REGIONS.contains(region)) {
            throw new IllegalArgumentException("Invalid SES region");
        }

        return clients.computeIfAbsent(
                region,
                id ->
                        SesV2Client.builder()
                                .region(Region.of(id))
                                .endpointOverride(
                                        URI.create("https://email." + id + ".amazonaws.com"))
                                .credentialsProvider(AnonymousCredentialsProvider.create())
                                .httpClient(http)
                                .overrideConfiguration(config)
                                .build());
    }

    void confirm(EmailConnection connection, String token) {
        String region = connection.text(AwsSesSettings.REGION);

        try (SnsClient sns =
                SnsClient.builder()
                        .region(Region.of(region))
                        .endpointOverride(URI.create("https://sns." + region + ".amazonaws.com"))
                        .credentialsProvider(credentials(connection))
                        .httpClient(http)
                        .overrideConfiguration(config)
                        .build()) {
            sns.confirmSubscription(request ->
                    request.topicArn(connection.text(AwsSesSettings.TOPIC))
                            .token(token)
                            .authenticateOnUnsubscribe("true"));
        }
    }

    @Override
    public void close() {
        clients.values().forEach(SesV2Client::close);
        http.close();
    }
}
