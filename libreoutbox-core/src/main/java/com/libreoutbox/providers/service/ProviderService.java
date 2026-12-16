// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.api.dto.PageResponse;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.crypto.SecureTokens;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.links.EmailLinks;
import com.libreoutbox.common.validation.EmailAddresses;
import com.libreoutbox.provider.api.EmailConnection;
import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.providers.api.dto.CreateProviderRequest;
import com.libreoutbox.providers.api.dto.FeedbackUrlResponse;
import com.libreoutbox.providers.api.dto.ProviderResponse;
import com.libreoutbox.providers.api.dto.ProviderTypeResponse;
import com.libreoutbox.providers.api.dto.UpdateProviderRequest;
import com.libreoutbox.providers.entity.Provider;
import com.libreoutbox.providers.mapper.ProviderMapper;
import com.libreoutbox.providers.model.TrackingSource;
import com.libreoutbox.providers.policy.AllowedProviderTypes;
import com.libreoutbox.providers.provider.EmailProviders;
import com.libreoutbox.providers.repository.ProviderRepository;
import com.libreoutbox.providers.validation.ProviderSettingsValidator;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages providers. The first provider of a workspace becomes its default; deleting the default
 * promotes the oldest remaining provider. Secret settings are write-only. Providers whose type
 * supports feedback get a webhook URL with a 256-bit random token, returned once (only its SHA-256
 * is stored) and rotatable.
 */
@Service
public class ProviderService {
    static final String AUDIT_TARGET = "provider";

    private static final int FEEDBACK_TOKEN_BYTES = 32;

    private final ProviderRepository providers;
    private final AllowedProviderTypes typePolicy;
    private final ProviderSettingsValidator settingsValidator;
    private final ProviderSecrets secrets;
    private final ProviderResolver resolver;
    private final EmailProviders providerTypes;
    private final AuditService audit;
    private final EmailLinks links;

    public ProviderService(
            ProviderRepository providers,
            AllowedProviderTypes typePolicy,
            ProviderSettingsValidator settingsValidator,
            ProviderSecrets secrets,
            ProviderResolver resolver,
            EmailProviders providerTypes,
            AuditService audit,
            EmailLinks links) {
        this.providers = providers;
        this.typePolicy = typePolicy;
        this.settingsValidator = settingsValidator;
        this.secrets = secrets;
        this.resolver = resolver;
        this.providerTypes = providerTypes;
        this.audit = audit;
        this.links = links;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProviderResponse> list(UUID workspaceId, Pageable pageable) {
        return PageResponse.of(
                providers.findByWorkspaceId(workspaceId, pageable),
                provider -> toResponse(provider, null));
    }

    @Transactional(readOnly = true)
    public ProviderResponse get(UUID workspaceId, UUID id) {
        return toResponse(require(workspaceId, id), null);
    }

    /** The provider types the workspace may configure. */
    public List<ProviderTypeResponse> providerTypes(UUID workspaceId) {
        return providerTypes.all().stream()
                .filter(provider -> typePolicy.allows(workspaceId, provider.type()))
                .map(ProviderMapper::toResponse)
                .toList();
    }

    @Transactional
    public ProviderResponse create(UUID workspaceId, CreateProviderRequest request) {
        typePolicy.requireAllowed(workspaceId, request.type());
        EmailProvider implementation = implementation(request.type());
        ProviderSettingsValidator.Resolved settings =
                settingsValidator.validateNew(
                        implementation.descriptor(), request.smtp(), request.settings());
        boolean first = !providers.existsByWorkspaceId(workspaceId);

        Provider provider = new Provider(workspaceId, request.name().trim(), request.type());
        provider.setFromEmail(EmailAddresses.normalize(request.fromEmail()));
        provider.setFromName(blankToNull(request.fromName()));
        provider.setReplyTo(EmailAddresses.normalize(blankToNull(request.replyTo())));
        provider.setDefault(first);
        provider.setSettings(settings.settings());
        provider.setMaxSendsPerSecond(request.maxSendsPerSecond());
        provider.setTrackingSource(
                trackingSource(implementation.descriptor(), request.trackingSource()));
        String token = implementation.feedback().isPresent() ? issueFeedbackToken(provider) : null;
        providers.save(provider);
        secrets.store(provider, settings.secrets());
        providers.flush();
        audit.record(workspaceId, "provider.created", AUDIT_TARGET, provider.getId());

        return toResponse(provider, token == null ? null : feedbackUrl(workspaceId, token));
    }

    @Transactional
    public ProviderResponse update(UUID workspaceId, UUID id, UpdateProviderRequest request) {
        Provider provider = require(workspaceId, id);
        typePolicy.requireAllowed(workspaceId, provider.getType());
        applySettings(provider, request);

        if (request.name() != null) {
            provider.setName(request.name().trim());
        }

        if (request.fromEmail() != null) {
            provider.setFromEmail(EmailAddresses.normalize(request.fromEmail()));
        }

        if (request.fromName() != null) {
            provider.setFromName(blankToNull(request.fromName()));
        }

        if (request.replyTo() != null) {
            provider.setReplyTo(EmailAddresses.normalize(blankToNull(request.replyTo())));
        }

        if (request.status() != null) {
            provider.setStatus(request.status());
        }

        if (request.maxSendsPerSecond() != null) {
            provider.setMaxSendsPerSecond(
                    request.maxSendsPerSecond() == 0 ? null : request.maxSendsPerSecond());
        }

        if (request.trackingSource() != null) {
            provider.setTrackingSource(
                    trackingSource(
                            implementation(provider.getType()).descriptor(),
                            request.trackingSource()));
        }

        audit.record(workspaceId, "provider.updated", AUDIT_TARGET, id);

        return toResponse(providers.saveAndFlush(provider), null);
    }

    @Transactional
    public void delete(UUID workspaceId, UUID id) {
        Provider provider = require(workspaceId, id);
        boolean wasDefault = provider.isDefault();
        providers.delete(provider);
        providers.flush();

        if (wasDefault) {
            providers.findByWorkspaceIdOrderByCreatedAtAscIdAsc(workspaceId).stream()
                    .findFirst()
                    .ifPresent(oldest -> oldest.setDefault(true));
        }

        audit.record(workspaceId, "provider.deleted", AUDIT_TARGET, id);
    }

    @Transactional
    public ProviderResponse makeDefault(UUID workspaceId, UUID id) {
        Provider provider = require(workspaceId, id);

        if (!provider.isDefault()) {
            providers
                    .findDefault(workspaceId)
                    .ifPresent(current -> {
                        current.setDefault(false);
                        // Clear the old default first so the unique key never sees two.
                        providers.saveAndFlush(current);
                    });
            provider.setDefault(true);
            audit.record(workspaceId, "provider.default_changed", AUDIT_TARGET, id);
        }

        return toResponse(providers.saveAndFlush(provider), null);
    }

    /**
     * Issues a new feedback webhook URL; the previous one stops working at once.
     *
     * @throws ApiException {@code PRECONDITION_FAILED} when the provider has no feedback
     */
    @Transactional
    public FeedbackUrlResponse rotateFeedbackUrl(UUID workspaceId, UUID id) {
        Provider provider = require(workspaceId, id);

        if (!hasFeedback(provider)) {
            throw ApiException.precondition("The provider's type has no feedback webhooks.");
        }

        String token = issueFeedbackToken(provider);
        audit.record(workspaceId, "provider.feedback_url_rotated", AUDIT_TARGET, id);

        return new FeedbackUrlResponse(feedbackUrl(workspaceId, token));
    }

    /** A provider ready for a test send, regardless of its status. */
    @Transactional(readOnly = true)
    public EmailConnection resolveForTest(UUID workspaceId, UUID id) {
        Provider provider = require(workspaceId, id);

        if (!typePolicy.allows(workspaceId, provider.getType())) {
            throw ApiException.precondition("The provider type is not allowed.");
        }

        return resolver.toEmailConnection(provider);
    }

    @Transactional
    public void recordTest(UUID workspaceId, UUID id, Instant at, boolean succeeded) {
        providers
                .findByIdAndWorkspaceId(id, workspaceId)
                .ifPresent(provider -> provider.recordTest(at, succeeded));
    }

    private void applySettings(Provider provider, UpdateProviderRequest request) {
        if (request.smtp() == null && request.settings() == null) {
            return;
        }

        ProviderSettingsValidator.Resolved settings =
                settingsValidator.validateUpdate(
                        implementation(provider.getType()).descriptor(),
                        provider.getSettings(),
                        secrets.secrets(provider),
                        request.smtp(),
                        request.settings());
        provider.setSettings(settings.settings());
        secrets.store(provider, settings.secrets());
    }

    /**
     * The requested tracking source (defaults to the type preference); {@code PROVIDER} requires a
     * type that reports opens and clicks.
     */
    private static TrackingSource trackingSource(
            ProviderDescriptor descriptor, TrackingSource requested) {
        if (requested == null) {
            return descriptor.defaultProviderTracking()
                    ? TrackingSource.PROVIDER
                    : TrackingSource.LIBREOUTBOX;
        }

        if (requested == TrackingSource.PROVIDER && !descriptor.engagementFeedback()) {
            throw ApiException.invalidField(
                    "trackingSource",
                    "NOT_SUPPORTED",
                    "This provider type does not report opens and clicks; LibreOutbox tracks them.");
        }

        return requested;
    }

    private EmailProvider implementation(String type) {
        return providerTypes
                .find(type)
                .orElseThrow(
                        () -> ApiException.invalidField("type", "NOT_ALLOWED", "is not installed"));
    }

    private boolean hasFeedback(Provider provider) {
        return providerTypes.find(provider.getType()).flatMap(EmailProvider::feedback).isPresent();
    }

    private ProviderResponse toResponse(Provider provider, String feedbackUrl) {
        List<String> secretNames =
                provider.hasSecret()
                        ? secrets.secrets(provider).keySet().stream().sorted().toList()
                        : List.of();

        return ProviderMapper.toResponse(provider, secretNames, hasFeedback(provider), feedbackUrl);
    }

    private static String issueFeedbackToken(Provider provider) {
        String token = SecureTokens.urlSafe(FEEDBACK_TOKEN_BYTES);
        provider.setFeedbackTokenHash(Hashes.sha256Hex(token));

        return token;
    }

    /** The workspace's feedback webhook URL (its template or the default). */
    private String feedbackUrl(UUID workspaceId, String token) {
        return links.providerFeedback(workspaceId, token);
    }

    private Provider require(UUID workspaceId, UUID id) {
        return providers
                .findByIdAndWorkspaceId(id, workspaceId)
                .orElseThrow(() -> ApiException.notFound("Provider"));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
