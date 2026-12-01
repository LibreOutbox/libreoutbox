// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * The Handlebars renderer service ({@code libreoutbox.renderer.*}), which validates templates on
 * save and renders every email; the backend never executes template code itself.
 *
 * @param url renderer base URLs: several replica URLs, or one service name whose DNS addresses are
 *     used as replicas (plain HTTP only; HTTPS URLs are used as they are)
 * @param token optional bearer token, required when the renderer sets {@code
 *     LIBREOUTBOX_RENDERER_TOKEN}; empty means none
 * @param connectTimeout connection timeout per replica
 * @param validateTimeout response timeout of a validation (the renderer's own limit is 5 s)
 * @param renderTimeout response timeout of a render batch (the renderer's own limit is 10 s)
 * @param batchSize recipients rendered per renderer call (the renderer accepts up to 1,000)
 * @param maxRequestBytes approximate request size at which a batch is split, below the renderer's
 *     16 MiB body limit
 * @param maxAttempts calls per request across replicas before the renderer counts as unavailable
 * @param retryBackoff base delay between attempts (doubled per attempt, with jitter)
 * @param maxRetryAfter longest {@code Retry-After} of a busy renderer that is waited for in line;
 *     longer ones end the call as unavailable
 * @param circuitFailureThreshold consecutive failures that open a replica's circuit breaker
 * @param circuitOpenDuration how long an open circuit rejects calls before one trial call
 * @param dnsRefresh how often a service name is resolved again to find replicas
 * @param unavailableRetryDelay how long messages wait before the next attempt while the renderer is
 *     unavailable (attempts are not counted, so an outage only delays mail)
 * @param healthCacheDuration how long a health check result is reused
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox.renderer")
public record RendererProperties(
        @DefaultValue("http://localhost:8090") @NotEmpty List<@NotNull URI> url,
        @Pattern(
                        regexp = "|[\\x21-\\x7e]{32,512}",
                        message = "must be 32 to 512 visible characters")
                String token,
        @DefaultValue("PT1S") @NotNull Duration connectTimeout,
        @DefaultValue("PT10S") @NotNull Duration validateTimeout,
        @DefaultValue("PT15S") @NotNull Duration renderTimeout,
        @DefaultValue("500") @Min(1) @Max(1000) int batchSize,
        @DefaultValue("8388608") @Min(65536) @Max(16000000) int maxRequestBytes,
        @DefaultValue("3") @Min(1) @Max(10) int maxAttempts,
        @DefaultValue("PT0.2S") @NotNull Duration retryBackoff,
        @DefaultValue("PT5S") @NotNull Duration maxRetryAfter,
        @DefaultValue("5") @Min(1) @Max(1000) int circuitFailureThreshold,
        @DefaultValue("PT30S") @NotNull Duration circuitOpenDuration,
        @DefaultValue("PT30S") @NotNull Duration dnsRefresh,
        @DefaultValue("PT30S") @NotNull Duration unavailableRetryDelay,
        @DefaultValue("PT10S") @NotNull Duration healthCacheDuration) {

    /** The token as an {@code Authorization} header value, or {@code null} without a token. */
    public String authorization() {
        return token == null || token.isBlank() ? null : "Bearer " + token;
    }

    /** Never prints the token. */
    @Override
    public String toString() {
        return "RendererProperties[url="
                + url
                + ", token="
                + (token == null ? "unset" : "set")
                + "]";
    }
}
