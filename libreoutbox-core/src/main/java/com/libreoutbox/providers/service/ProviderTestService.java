// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.service;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.web.FixedWindowRateLimiter;
import com.libreoutbox.contacts.service.SuppressionService;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.providers.api.dto.ProviderTestResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

/**
 * Sends a test email through a provider and records the outcome. The send happens outside any
 * database transaction because provider calls can take up to their network timeouts. Test sends are
 * limited per workspace ({@value #TESTS_PER_HOUR} per hour and node, like other per-node limits)
 * and never reach a suppressed address, which is reported with the same code as a suppressed
 * message ({@value #SUPPRESSED_ADDRESS}) and does not count as a provider test.
 */
@Slf4j
@Service
public class ProviderTestService {
    static final String SUBJECT = "LibreOutbox test email";

    /** Test sends per workspace, hour and API node. */
    static final int TESTS_PER_HOUR = 30;

    /** The error code of a suppressed recipient, as for messages to a suppressed address. */
    static final String SUPPRESSED_ADDRESS = "SUPPRESSED_ADDRESS";

    private static final int MAX_TRACKED_WORKSPACES = 10_000;

    private final ProviderService providers;
    private final ProviderResolver resolver;
    private final SuppressionService suppressions;
    private final Clock clock;
    private final FixedWindowRateLimiter limiter;

    public ProviderTestService(
            ProviderService providers,
            ProviderResolver resolver,
            SuppressionService suppressions,
            Clock clock) {
        this.providers = providers;
        this.resolver = resolver;
        this.suppressions = suppressions;
        this.clock = clock;
        this.limiter =
                new FixedWindowRateLimiter(
                        TESTS_PER_HOUR, Duration.ofHours(1), MAX_TRACKED_WORKSPACES, clock);
    }

    /**
     * Sends a test email to {@code to}.
     *
     * @throws ApiException {@code RATE_LIMITED} when the workspace sent too many tests this hour
     */
    public ProviderTestResponse test(UUID workspaceId, UUID providerId, String to) {
        EmailConnection provider = providers.resolveForTest(workspaceId, providerId);
        requireWithinLimit(workspaceId);

        if (suppressions.isSuppressed(workspaceId, to)) {
            return new ProviderTestResponse(
                    false,
                    SUPPRESSED_ADDRESS,
                    "The address is suppressed and receives no email.",
                    clock.instant());
        }

        ProviderTestResponse response = send(provider, to);
        providers.recordTest(workspaceId, providerId, response.testedAt(), response.success());

        return response;
    }

    private void requireWithinLimit(UUID workspaceId) {
        if (!limiter.tryAcquire(workspaceId.toString())) {
            throw new ApiException(
                    ErrorCode.RATE_LIMITED, "Too many test emails. Try again later.");
        }
    }

    private ProviderTestResponse send(EmailConnection provider, String to) {
        return switch (resolver.sendNow(provider, testEmail(provider, to))) {
            case SendResult.Accepted accepted ->
                    new ProviderTestResponse(
                            true,
                            null,
                            "The test email was accepted for delivery.",
                            clock.instant());
            case SendResult.Failed failed -> {
                log.info("Provider test failed with {}", failed.failure().code());

                yield new ProviderTestResponse(
                        false,
                        failed.failure().code(),
                        failed.failure().message(),
                        clock.instant());
            }
        };
    }

    private static OutboundEmail testEmail(EmailConnection provider, String to) {
        String reference = UUID.randomUUID().toString();
        String messageId =
                "<" + reference + "@" + OutboundEmail.domainOf(provider.fromEmail()) + ">";
        String html =
                "<p>This is a test email from LibreOutbox.</p><p>The provider <strong>"
                        + HtmlUtils.htmlEscape(providerName(provider))
                        + "</strong> works.</p>";
        String text = "This is a test email from LibreOutbox. The provider works.";

        return OutboundEmail.from(
                provider,
                reference,
                to,
                SUBJECT,
                html,
                text,
                Map.of(OutboundEmail.MESSAGE_ID, messageId));
    }

    private static String providerName(EmailConnection provider) {
        return provider.fromName() != null ? provider.fromName() : provider.fromEmail();
    }
}
