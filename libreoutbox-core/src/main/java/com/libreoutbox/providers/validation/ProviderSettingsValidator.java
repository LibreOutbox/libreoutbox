// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.validation;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.network.DestinationPolicy;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SettingField;
import com.libreoutbox.provider.api.SettingType;
import com.libreoutbox.provider.api.SettingsValidator;
import com.libreoutbox.providers.api.dto.SmtpSettingsRequest;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Turns the settings of a create or update request into validated settings and secrets for the
 * provider's type: accepts the {@code smtp} shortcut for SMTP, merges updates with the stored
 * values (a null value removes a setting; omitted secrets are kept, an empty secret clears it),
 * validates against the provider's setting fields and checks host names with the SSRF policy. Field
 * errors are reported as {@code settings.<name>} (or {@code smtp.<name>} for the shortcut).
 */
@Component
@RequiredArgsConstructor
public class ProviderSettingsValidator {
    static final String SMTP = "SMTP";
    static final String SMTP_FIELD = "smtp";
    static final String SETTINGS_FIELD = "settings";

    private final DestinationPolicy destinations;

    /** Validated settings of a provider. */
    public record Resolved(Map<String, Object> settings, Map<String, String> secrets) {
        @Override
        public String toString() {
            return "Resolved[settings=" + settings + ", secrets=" + secrets.keySet() + "]";
        }
    }

    /** Settings of a new provider. */
    public Resolved validateNew(
            ProviderDescriptor descriptor, SmtpSettingsRequest smtp, Map<String, Object> settings) {
        requireSingleSource(descriptor, smtp, settings);

        if (SMTP.equals(descriptor.type()) && smtp == null && settings == null) {
            throw ApiException.invalidField(
                    SMTP_FIELD, "REQUIRED", "is required for SMTP providers");
        }

        Input input = input(smtp, settings);
        Map<String, Object> values = new HashMap<>();
        Map<String, String> secrets = new HashMap<>();
        input.values.forEach((name, value) -> merge(descriptor, values, secrets, name, value));

        return validate(descriptor, input.prefix, values, secrets);
    }

    /** Settings of an existing provider after a partial update. */
    public Resolved validateUpdate(
            ProviderDescriptor descriptor,
            Map<String, Object> currentSettings,
            Map<String, String> currentSecrets,
            SmtpSettingsRequest smtp,
            Map<String, Object> settings) {
        requireSingleSource(descriptor, smtp, settings);
        Input input = input(smtp, settings);
        Map<String, Object> values = new HashMap<>(currentSettings);
        Map<String, String> secrets = new HashMap<>(currentSecrets);
        input.values.forEach((name, value) -> merge(descriptor, values, secrets, name, value));

        return validate(descriptor, input.prefix, values, secrets);
    }

    private static void merge(
            ProviderDescriptor descriptor,
            Map<String, Object> values,
            Map<String, String> secrets,
            String name,
            Object value) {
        boolean secret = descriptor.setting(name).map(SettingField::secret).orElse(false);

        if (secret && (value == null || "".equals(value))) {
            secrets.remove(name);
        } else if (secret) {
            secrets.put(name, String.valueOf(value));
        } else if (value == null) {
            values.remove(name);
        } else {
            values.put(name, value);
        }
    }

    private Resolved validate(
            ProviderDescriptor descriptor,
            String prefix,
            Map<String, Object> values,
            Map<String, String> secrets) {
        SettingsValidator.Result result = SettingsValidator.validate(descriptor, values, secrets);

        if (!result.valid()) {
            List<FieldErrorResponse> errors =
                    result.violations().stream()
                            .map(violation ->
                                    new FieldErrorResponse(
                                            prefix + "." + violation.field(),
                                            violation.code(),
                                            violation.message()))
                            .toList();

            throw new ApiException(
                    ErrorCode.VALIDATION_FAILED,
                    ErrorCode.VALIDATION_FAILED.defaultMessage(),
                    errors);
        }

        checkHosts(descriptor, prefix, result.settings());

        return new Resolved(result.settings(), result.secrets());
    }

    private void checkHosts(
            ProviderDescriptor descriptor, String prefix, Map<String, Object> settings) {
        for (SettingField field : descriptor.settings()) {
            if (field.type() == SettingType.HOSTNAME
                    && settings.get(field.name()) instanceof String host) {
                destinations.resolve(host, prefix + "." + field.name());
            }
        }
    }

    private static void requireSingleSource(
            ProviderDescriptor descriptor, SmtpSettingsRequest smtp, Map<String, Object> settings) {
        if (smtp == null) {
            return;
        }

        if (!SMTP.equals(descriptor.type())) {
            throw ApiException.invalidField(
                    SMTP_FIELD, "NOT_ALLOWED", "is only allowed for SMTP providers");
        }

        if (settings != null) {
            throw ApiException.invalidField(
                    SMTP_FIELD, "NOT_ALLOWED", "cannot be combined with settings");
        }
    }

    private static Input input(SmtpSettingsRequest smtp, Map<String, Object> settings) {
        if (smtp == null) {
            return new Input(SETTINGS_FIELD, settings == null ? Map.of() : settings);
        }

        Map<String, Object> values = new LinkedHashMap<>();
        putIfPresent(values, "host", smtp.host());
        putIfPresent(values, "port", smtp.port());
        putIfPresent(values, "security", smtp.security() == null ? null : smtp.security().name());
        putIfPresent(values, "password", smtp.password());

        if (smtp.username() != null) {
            values.put("username", smtp.username().isBlank() ? null : smtp.username());
        }

        return new Input(SMTP_FIELD, values);
    }

    private static void putIfPresent(Map<String, Object> values, String name, Object value) {
        if (value != null) {
            values.put(name, value);
        }
    }

    private record Input(String prefix, Map<String, Object> values) {}
}
