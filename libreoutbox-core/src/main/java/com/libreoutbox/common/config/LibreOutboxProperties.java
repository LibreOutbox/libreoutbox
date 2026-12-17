// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Typed operational settings of LibreOutbox ({@code libreoutbox.*}). Every value has a safe default
 * so the server starts with only a database and an encryption key.
 *
 * <p>{@code publicUrl} is the server's own public base URL. Followed by {@code /mcp}, it is the MCP
 * server's URL unless {@code libreoutbox.mcp.url} names another one (instance-wide: access tokens
 * are bound to it, and the embedded OAuth authorization server lives below it), and it is the
 * default base of the links in emails (unsubscribe, open pixel, click redirect) and of provider
 * feedback webhook URLs. Workspaces can replace those links with their own URL templates; build
 * them only through {@code EmailLinks}, never from this URL directly. {@code dashboardUrl} is the
 * dashboard's public base URL, used for links people open in the dashboard, such as invitation
 * links ({@code <dashboardUrl>/invitations/accept?token=...}).
 */
@Validated
@ConfigurationProperties(prefix = "libreoutbox")
public record LibreOutboxProperties(
        @DefaultValue("http://localhost:8080") @NotNull String publicUrl,
        @DefaultValue("http://localhost:3000") @NotNull @Pattern(regexp = ABSOLUTE_HTTP_URL)
                String dashboardUrl,
        @DefaultValue({"api", "worker", "scheduler"}) @NotEmpty Set<NodeRole> roles,
        @DefaultValue @Valid Identity identity,
        @DefaultValue @Valid Security security,
        @DefaultValue @Valid Network network,
        @DefaultValue @Valid Encryption encryption,
        @DefaultValue @Valid Delivery delivery,
        @DefaultValue @Valid Sequences sequences,
        @DefaultValue @Valid Database database) {

    /**
     * An absolute http(s) URL without query or fragment, such as {@code https://app.example.com}.
     */
    public static final String ABSOLUTE_HTTP_URL = "https?://[^\\s/?#]+(/[^\\s?#]*)?";

    /** {@link #dashboardUrl()} without trailing slashes, ready to append a path. */
    public String dashboardBaseUrl() {
        return dashboardUrl.replaceAll("/+$", "");
    }

    /**
     * Built-in accounts and sessions. {@code setupCode}: an explicit first-run setup code (for
     * automated or multi-node installations); when empty, a one-time code is generated on start-up.
     */
    public record Identity(
            @DefaultValue("false") boolean signupEnabled,
            @Pattern(regexp = "^$|^.{12,64}$") String setupCode,
            @DefaultValue("P14D") @NotNull Duration sessionTtl,
            @DefaultValue("P2D") @NotNull Duration sessionIdleTimeout,
            @DefaultValue("true") boolean secureCookies,
            @DefaultValue("5") @Min(1) int maxLoginFailures,
            @DefaultValue("PT15M") @NotNull Duration loginFailureWindow,
            @DefaultValue("P7D") @NotNull Duration invitationTtl) {}

    /**
     * HTTP security: which paths the LibreOutbox filter chain owns, CORS, request limits and the
     * cookie domain. Set {@code cookieDomain} (for example {@code example.com}) when the dashboard
     * and the API run on different subdomains, so the dashboard can read the CSRF cookie; leave it
     * empty otherwise. {@code maxConcurrentRequests} bounds the API requests a node handles at once
     * (others wait up to {@code concurrencyWait}, then get {@code 503}): virtual threads put no
     * limit on concurrency, and without one, requests that briefly need a second pooled connection
     * could take every connection and wait for each other. Keep the connection pool at least twice
     * as large.
     */
    public record Security(
            @DefaultValue("/**") List<String> pathPatterns,
            @DefaultValue List<String> allowedOrigins,
            @DefaultValue("1048576") @Min(1024) long maxRequestBytes,
            @Pattern(regexp = "^$|^[A-Za-z0-9.-]{1,253}$") String cookieDomain,
            @DefaultValue("16") @Min(1) @Max(10000) int maxConcurrentRequests,
            @DefaultValue("PT10S") @NotNull Duration concurrencyWait) {}

    /**
     * Outbound connections to user-configured hosts (SMTP, webhooks). Private, loopback and
     * link-local destinations, and plain-HTTP webhook and email link URLs, are refused unless
     * {@code allowPrivateNetworks} is set.
     */
    public record Network(
            @DefaultValue("false") boolean allowPrivateNetworks,
            @DefaultValue("PT10S") @NotNull Duration connectTimeout,
            @DefaultValue("PT30S") @NotNull Duration readTimeout) {}

    /**
     * Key-encryption keys as {@code id:base64Key} entries separated by commas; the first entry
     * encrypts new secrets, the others only decrypt (rotation).
     */
    public record Encryption(String keys) {}

    /**
     * Email delivery queue.
     *
     * @param enabled run the delivery and campaign consumers on {@code worker} nodes
     * @param pollInterval pause between claims when the queue had nothing due
     * @param batchSize messages claimed per lane and claim; rendering, sending and persisting
     *     happen per batch (the renderer works best with 500 to 1000 recipients per template)
     * @param lanesPerClaim providers (lanes) claimed per claim transaction
     * @param concurrency lane batches processed in parallel per node
     * @param maxAttempts submission attempts before a message fails
     * @param lease how long a claimed batch is reserved; must exceed the time to render and send
     *     one batch, after which a crashed worker's batch is claimed again
     * @param defaultSendsPerSecond rate limit of providers without their own
     * @param laneRecheck how long an empty lane is checked again before it goes idle
     * @param drainTimeout how long shutdown waits for batches in flight
     * @param contentRetention how long render data and tracked links are kept
     */
    public record Delivery(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("PT1S") @NotNull Duration pollInterval,
            @DefaultValue("200") @Min(1) @Max(1000) int batchSize,
            @DefaultValue("16") @Min(1) @Max(200) int lanesPerClaim,
            @DefaultValue("8") @Min(1) @Max(128) int concurrency,
            @DefaultValue("12") @Min(1) @Max(30) int maxAttempts,
            @DefaultValue("PT5M") @NotNull Duration lease,
            @DefaultValue("500") @Min(1) @Max(100000) int defaultSendsPerSecond,
            @DefaultValue("PT30S") @NotNull Duration laneRecheck,
            @DefaultValue("PT30S") @NotNull Duration drainTimeout,
            @DefaultValue("P30D") @NotNull Duration contentRetention) {}

    /**
     * Sequence runtime on the Flowable process engine. {@code enabled}: whether {@code worker}
     * nodes execute sequence jobs (a maintenance switch); {@code scheduleInterval}: how often due
     * sequence schedules are fired; {@code batchSize}: contacts enrolled per transaction when a
     * schedule fires; {@code maxStepsPerRun}: protection against runaway loops.
     */
    public record Sequences(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("PT10S") @NotNull Duration scheduleInterval,
            @DefaultValue("100") @Min(1) @Max(1000) int batchSize,
            @DefaultValue("200") @Min(10) int maxStepsPerRun,
            @DefaultValue @Valid Engine engine,
            @DefaultValue @Valid Webhooks webhooks) {}

    /**
     * The Flowable job executor of {@code worker} nodes. {@code threads} jobs run concurrently per
     * node (each holds one database connection, so keep it well below the connection pool size);
     * {@code queueCapacity} acquired jobs wait for a thread; every acquisition locks up to {@code
     * jobsPerAcquisition} due jobs and {@code timersPerAcquisition} due timers for {@code
     * jobLockTime}, polling every {@code acquireInterval} when idle. Failed jobs are retried {@code
     * jobRetries} times, {@code retryDelay} apart, before the run fails. {@code
     * definitionCacheSize} bounds the parsed process definitions and sequence definitions kept in
     * memory. {@code globalAcquireLock} serializes acquisition across nodes, which avoids
     * optimistic-locking conflicts when several workers poll the same job table.
     */
    public record Engine(
            @DefaultValue("8") @Min(1) @Max(128) int threads,
            @DefaultValue("256") @Min(1) int queueCapacity,
            @DefaultValue("64") @Min(1) @Max(1000) int jobsPerAcquisition,
            @DefaultValue("64") @Min(1) @Max(1000) int timersPerAcquisition,
            @DefaultValue("PT5S") @NotNull Duration acquireInterval,
            @DefaultValue("PT5M") @NotNull Duration jobLockTime,
            @DefaultValue("3") @Min(1) @Max(20) int jobRetries,
            @DefaultValue("PT1M") @NotNull Duration retryDelay,
            @DefaultValue("1000") @Min(10) int definitionCacheSize,
            @DefaultValue("true") boolean globalAcquireLock) {}

    /**
     * Workers calling the endpoints of WEBHOOK steps outside of any database transaction: every
     * {@code pollInterval} a {@code worker} node locks up to {@code batchSize} pending calls for
     * {@code lockTime} (a crashed node's calls are picked up again afterwards).
     */
    public record Webhooks(
            @DefaultValue("PT1S") @NotNull Duration pollInterval,
            @DefaultValue("20") @Min(1) @Max(200) int batchSize,
            @DefaultValue("PT2M") @NotNull Duration lockTime) {}

    /** Whether the node has the given role. */
    public boolean hasRole(NodeRole role) {
        return roles.contains(role);
    }

    /** Schema management. */
    public record Database(@DefaultValue("true") boolean migrate) {}
}
