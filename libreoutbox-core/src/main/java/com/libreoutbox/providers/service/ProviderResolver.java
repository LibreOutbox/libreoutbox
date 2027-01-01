// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.service;

import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.OutboundEmail;
import com.libreoutbox.provider.api.SendResult;
import com.libreoutbox.providers.entity.Provider;
import com.libreoutbox.providers.model.FeedbackTarget;
import com.libreoutbox.providers.model.ProviderRoute;
import com.libreoutbox.providers.model.ProviderStatus;
import com.libreoutbox.providers.model.TrackingSource;
import com.libreoutbox.providers.policy.AllowedProviderTypes;
import com.libreoutbox.providers.provider.EmailProviders;
import com.libreoutbox.providers.repository.ProviderRepository;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves the provider to send through, for messaging, sequences and campaigns, and the provider a
 * feedback webhook belongs to. Failures are {@code PRECONDITION_FAILED} with a message explaining
 * what the workspace must fix.
 */
@Service
@RequiredArgsConstructor
public class ProviderResolver {
    private final ProviderRepository providers;
    private final AllowedProviderTypes typePolicy;
    private final ProviderSecrets secrets;
    private final EmailProviders providerTypes;

    /**
     * The given provider, or the workspace default when {@code providerId} is {@code null}, with
     * decrypted settings.
     */
    @Transactional(readOnly = true)
    public EmailConnection resolve(UUID workspaceId, UUID providerId) {
        Provider provider =
                find(workspaceId, providerId)
                        .orElseThrow(() ->
                                ApiException.precondition(
                                        providerId == null
                                                ? "The workspace has no default provider."
                                                : "The provider does not exist."));

        if (provider.getStatus() == ProviderStatus.DISABLED) {
            throw ApiException.precondition("The provider is disabled.");
        }

        if (!typePolicy.allows(workspaceId, provider.getType())) {
            throw ApiException.precondition("The provider type is not allowed for this workspace.");
        }

        return toEmailConnection(provider);
    }

    /**
     * Whether {@link #resolve} would succeed, checked without decrypting secrets and without
     * throwing, so callers can test a provider inside their own transaction (for example when
     * accepting a message) without marking it rollback-only.
     */
    @Transactional(readOnly = true)
    public boolean isUsable(UUID workspaceId, UUID providerId) {
        return route(workspaceId, providerId).isPresent();
    }

    /** The usable provider's identity and rate limit, without decrypting secrets. */
    @Transactional(readOnly = true)
    public Optional<ProviderRoute> route(UUID workspaceId, UUID providerId) {
        return find(workspaceId, providerId)
                .filter(candidate -> candidate.getStatus() != ProviderStatus.DISABLED)
                .filter(candidate -> typePolicy.allows(workspaceId, candidate.getType()))
                .map(candidate ->
                        new ProviderRoute(
                                candidate.getId(),
                                candidate.getType(),
                                maxSendsPerSecond(candidate),
                                trackingSource(candidate)));
    }

    /** The provider's own limit, else what its type suggests for its settings, else null. */
    private Integer maxSendsPerSecond(Provider provider) {
        if (provider.getMaxSendsPerSecond() != null) {
            return provider.getMaxSendsPerSecond();
        }

        OptionalInt suggested =
                providerTypes
                        .find(provider.getType())
                        .map(type -> type.defaultSendsPerSecond(provider.getSettings()))
                        .orElse(OptionalInt.empty());

        return suggested.isPresent() ? suggested.getAsInt() : null;
    }

    /**
     * Who tracks opens and clicks for the provider: the provider only when it is configured so and
     * its type reports opens and clicks.
     */
    private TrackingSource trackingSource(Provider provider) {
        boolean reportsEngagement =
                providerTypes
                        .find(provider.getType())
                        .map(type -> type.descriptor().engagementFeedback())
                        .orElse(false);

        return reportsEngagement ? provider.getTrackingSource() : TrackingSource.LIBREOUTBOX;
    }

    /**
     * The provider whose feedback webhook URL carries the token, with its type's feedback handler.
     * Tokens are 256-bit random values, so finding the row by the token's SHA-256 reveals nothing
     * through timing; disabled providers still accept feedback for mail already sent.
     */
    @Transactional(readOnly = true)
    public Optional<FeedbackTarget> feedbackTarget(String token) {
        if (token == null || token.length() < 32 || token.length() > 128) {
            return Optional.empty();
        }

        return providers
                .findByFeedbackTokenHash(Hashes.sha256Hex(token))
                .flatMap(provider ->
                        providerTypes
                                .find(provider.getType())
                                .flatMap(EmailProvider::feedback)
                                .map(handler ->
                                        new FeedbackTarget(toEmailConnection(provider), handler)));
    }

    /** Sends one email synchronously (test sends and previews). */
    public SendResult sendNow(EmailConnection provider, OutboundEmail email) {
        return providerTypes.sendOne(provider, email);
    }

    EmailConnection toEmailConnection(Provider provider) {
        return new EmailConnection(
                provider.getId(),
                provider.getWorkspaceId(),
                provider.getType(),
                provider.getFromEmail(),
                provider.getFromName(),
                provider.getReplyTo(),
                provider.getSettings(),
                secrets.secrets(provider));
    }

    private Optional<Provider> find(UUID workspaceId, UUID providerId) {
        return providerId == null
                ? providers.findDefault(workspaceId)
                : providers.findByIdAndWorkspaceId(providerId, workspaceId);
    }
}
