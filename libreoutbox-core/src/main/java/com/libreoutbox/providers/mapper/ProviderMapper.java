// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.mapper;

import com.libreoutbox.provider.api.EmailProvider;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SettingField;
import com.libreoutbox.providers.api.dto.ProviderFeedbackResponse;
import com.libreoutbox.providers.api.dto.ProviderResponse;
import com.libreoutbox.providers.api.dto.ProviderSettingResponse;
import com.libreoutbox.providers.api.dto.ProviderTypeResponse;
import com.libreoutbox.providers.api.dto.SmtpSettingsResponse;
import com.libreoutbox.providers.entity.Provider;
import com.libreoutbox.providers.model.SmtpSecurity;
import com.libreoutbox.providers.model.TrackingSource;
import java.util.List;
import java.util.Map;

/** Maps providers and provider descriptors to responses. Secrets never leave the entity. */
public final class ProviderMapper {
    private static final String SMTP = "SMTP";

    private ProviderMapper() {}

    /**
     * The response of a provider.
     *
     * @param secretNames the names of the stored secrets
     * @param feedbackSupported whether the provider accepts feedback webhooks
     * @param feedbackUrl the webhook URL when it was just issued, otherwise {@code null}
     */
    public static ProviderResponse toResponse(
            Provider provider,
            List<String> secretNames,
            boolean feedbackSupported,
            String feedbackUrl) {
        return new ProviderResponse(
                provider.getId(),
                provider.getName(),
                provider.getType(),
                provider.getFromEmail(),
                provider.getFromName(),
                provider.getReplyTo(),
                SMTP.equals(provider.getType()) ? toSmtpResponse(provider, secretNames) : null,
                Map.copyOf(provider.getSettings()),
                List.copyOf(secretNames),
                provider.getMaxSendsPerSecond(),
                new ProviderFeedbackResponse(
                        feedbackSupported, provider.getFeedbackTokenHash() != null, feedbackUrl),
                provider.getTrackingSource(),
                provider.isDefault(),
                provider.getStatus(),
                provider.getLastTestedAt(),
                provider.getLastTestSucceeded(),
                provider.getCreatedAt(),
                provider.getUpdatedAt());
    }

    public static ProviderTypeResponse toResponse(EmailProvider provider) {
        ProviderDescriptor descriptor = provider.descriptor();

        return new ProviderTypeResponse(
                descriptor.type(),
                descriptor.displayName(),
                descriptor.developmentOnly(),
                descriptor.deliveryFeedback(),
                provider.feedback().isPresent(),
                descriptor.engagementFeedback(),
                descriptor.defaultProviderTracking()
                        ? TrackingSource.PROVIDER
                        : TrackingSource.LIBREOUTBOX,
                descriptor.settings().stream().map(ProviderMapper::toResponse).toList());
    }

    private static ProviderSettingResponse toResponse(SettingField field) {
        return new ProviderSettingResponse(
                field.name(),
                field.label(),
                field.type().name(),
                field.required(),
                field.secret(),
                field.maxLength(),
                field.min(),
                field.max(),
                field.allowedValues(),
                field.defaultValue(),
                field.description());
    }

    private static SmtpSettingsResponse toSmtpResponse(
            Provider provider, List<String> secretNames) {
        Map<String, Object> settings = provider.getSettings();
        Object security = settings.get("security");

        return new SmtpSettingsResponse(
                (String) settings.get("host"),
                settings.get("port") instanceof Number port ? port.intValue() : 0,
                security == null ? null : SmtpSecurity.valueOf(security.toString()),
                (String) settings.get("username"),
                secretNames.contains("password"));
    }
}
