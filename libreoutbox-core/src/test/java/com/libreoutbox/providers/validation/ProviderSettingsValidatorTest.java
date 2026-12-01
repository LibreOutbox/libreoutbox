// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.providers.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.network.DestinationPolicy;
import com.libreoutbox.provider.api.ProviderDescriptor;
import com.libreoutbox.provider.api.SettingField;
import com.libreoutbox.provider.api.SettingType;
import com.libreoutbox.providers.api.dto.SmtpSettingsRequest;
import com.libreoutbox.providers.model.SmtpSecurity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProviderSettingsValidatorTest {
    private static final ProviderDescriptor SMTP =
            new ProviderDescriptor(
                    "SMTP",
                    "SMTP",
                    List.of(
                            SettingField.builder("host", "Host", SettingType.HOSTNAME)
                                    .required()
                                    .build(),
                            SettingField.builder("port", "Port", SettingType.INTEGER)
                                    .required()
                                    .range(1, 65535)
                                    .build(),
                            SettingField.builder("security", "Security", SettingType.ENUM)
                                    .required()
                                    .allowedValues(List.of("STARTTLS", "TLS", "NONE"))
                                    .build(),
                            SettingField.builder("username", "User", SettingType.STRING).build(),
                            SettingField.builder("password", "Password", SettingType.STRING)
                                    .secret()
                                    .build()),
                    10,
                    false,
                    false,
                    false);
    private static final ProviderDescriptor BREVO =
            new ProviderDescriptor(
                    "BREVO",
                    "Brevo",
                    List.of(
                            SettingField.builder("apiKey", "Key", SettingType.STRING)
                                    .required()
                                    .secret()
                                    .build()),
                    10,
                    true,
                    false,
                    false);

    private final DestinationPolicy destinations = mock(DestinationPolicy.class);
    private final ProviderSettingsValidator validator = new ProviderSettingsValidator(destinations);

    @Test
    void given_smtpShortcut_when_validateNew_then_settingsAndSecretsSplitAndHostChecked() {
        // GIVEN
        SmtpSettingsRequest smtp =
                new SmtpSettingsRequest(
                        "SMTP.example.com", 587, SmtpSecurity.STARTTLS, "user", "pw");

        // WHEN
        ProviderSettingsValidator.Resolved resolved = validator.validateNew(SMTP, smtp, null);

        // THEN
        assertThat(resolved.settings())
                .containsEntry("host", "smtp.example.com")
                .containsEntry("port", 587L);
        assertThat(resolved.secrets()).containsEntry("password", "pw");
        assertThat(resolved.toString()).doesNotContain("pw");
        verify(destinations).resolve("smtp.example.com", "smtp.host");
    }

    @Test
    void given_updateWithRemovalsAndClearedSecret_when_validateUpdate_then_merged() {
        // GIVEN
        Map<String, Object> changes = new HashMap<>();
        changes.put("username", null);
        changes.put("password", "");
        changes.put("port", 2525);

        // WHEN
        ProviderSettingsValidator.Resolved resolved =
                validator.validateUpdate(
                        SMTP,
                        Map.of(
                                "host",
                                "smtp.example.com",
                                "port",
                                587L,
                                "security",
                                "TLS",
                                "username",
                                "u"),
                        Map.of("password", "old"),
                        null,
                        changes);

        // THEN
        assertThat(resolved.settings()).containsEntry("port", 2525L).doesNotContainKey("username");
        assertThat(resolved.secrets()).isEmpty();
    }

    @Test
    void given_invalidInputs_when_validate_then_fieldErrors() {
        // WHEN
        ApiException missingSmtp =
                catchThrowableOfType(
                        ApiException.class, () -> validator.validateNew(SMTP, null, null));
        ApiException smtpForBrevo =
                catchThrowableOfType(
                        ApiException.class,
                        () ->
                                validator.validateNew(
                                        BREVO,
                                        new SmtpSettingsRequest(
                                                "h", 25, SmtpSecurity.NONE, null, null),
                                        null));
        ApiException both =
                catchThrowableOfType(
                        ApiException.class,
                        () ->
                                validator.validateNew(
                                        SMTP,
                                        new SmtpSettingsRequest(
                                                "h", 25, SmtpSecurity.NONE, null, null),
                                        Map.of()));
        ApiException missingKey =
                catchThrowableOfType(
                        ApiException.class, () -> validator.validateNew(BREVO, null, Map.of()));

        // THEN
        assertThat(missingSmtp.fieldErrors().getFirst().field()).isEqualTo("smtp");
        assertThat(smtpForBrevo.fieldErrors().getFirst().code()).isEqualTo("NOT_ALLOWED");
        assertThat(both.fieldErrors().getFirst().code()).isEqualTo("NOT_ALLOWED");
        assertThat(missingKey.fieldErrors().getFirst().field()).isEqualTo("settings.apiKey");
    }
}
