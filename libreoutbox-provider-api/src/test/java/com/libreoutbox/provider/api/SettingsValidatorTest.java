// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class SettingsValidatorTest {
    private static final ProviderDescriptor DESCRIPTOR =
            new ProviderDescriptor(
                    "TEST",
                    "Test",
                    List.of(
                            SettingField.builder("host", "Host", SettingType.HOSTNAME)
                                    .required()
                                    .maxLength(253)
                                    .build(),
                            SettingField.builder("port", "Port", SettingType.INTEGER)
                                    .required()
                                    .range(1, 65535)
                                    .build(),
                            SettingField.builder("security", "Security", SettingType.ENUM)
                                    .allowedValues(List.of("TLS", "NONE"))
                                    .defaultValue("TLS")
                                    .build(),
                            SettingField.builder("sandbox", "Sandbox", SettingType.BOOLEAN).build(),
                            SettingField.builder("label", "Label", SettingType.STRING)
                                    .maxLength(5)
                                    .build(),
                            SettingField.builder("password", "Password", SettingType.STRING)
                                    .secret()
                                    .build()),
                    10,
                    false,
                    false,
                    false);

    @Test
    void given_validSettings_when_validate_then_normalizedWithDefaults() {
        // GIVEN
        Map<String, Object> settings = Map.of("host", " SMTP.Example.COM ", "port", "587");

        // WHEN
        SettingsValidator.Result result =
                SettingsValidator.validate(DESCRIPTOR, settings, Map.of("password", " p w "));

        // THEN
        assertThat(result.valid()).isTrue();
        assertThat(result.settings())
                .containsEntry("host", "smtp.example.com")
                .containsEntry("port", 587L)
                .containsEntry("security", "TLS");
        assertThat(result.secrets()).containsEntry("password", " p w ");
        assertThat(result.toString()).doesNotContain(" p w ");
    }

    static Stream<Arguments> invalidSettings() {
        return Stream.of(
                Arguments.of(Map.of("port", 25), "host", "REQUIRED"),
                Arguments.of(Map.of("host", "a b", "port", 25), "host", "INVALID"),
                Arguments.of(Map.of("host", "x", "port", 70000), "port", "RANGE"),
                Arguments.of(Map.of("host", "x", "port", "abc"), "port", "INVALID"),
                Arguments.of(Map.of("host", "x", "port", 2.5), "port", "INVALID"),
                Arguments.of(
                        Map.of("host", "x", "port", 25, "security", "SSL"), "security", "INVALID"),
                Arguments.of(
                        Map.of("host", "x", "port", 25, "sandbox", "yes"), "sandbox", "INVALID"),
                Arguments.of(
                        Map.of("host", "x", "port", 25, "label", "toolong"), "label", "LENGTH"),
                Arguments.of(
                        Map.of("host", "x", "port", 25, "label", "a\u0007b"), "label", "INVALID"),
                Arguments.of(Map.of("host", "x", "port", 25, "label", 5), "label", "INVALID"),
                Arguments.of(
                        Map.of("host", "x", "port", 25, "unknown", 1), "unknown", "NOT_ALLOWED"),
                Arguments.of(
                        Map.of("host", "x", "port", 25, "password", "p"),
                        "password",
                        "NOT_ALLOWED"));
    }

    @ParameterizedTest
    @MethodSource("invalidSettings")
    void given_invalidSettings_when_validate_then_violationReported(
            Map<String, Object> settings, String field, String code) {
        // WHEN
        SettingsValidator.Result result =
                SettingsValidator.validate(DESCRIPTOR, settings, Map.of());

        // THEN
        assertThat(result.valid()).isFalse();
        assertThat(result.violations())
                .anySatisfy(violation -> {
                    assertThat(violation.field()).isEqualTo(field);
                    assertThat(violation.code()).isEqualTo(code);
                });
    }

    @Test
    void given_booleanAsTextAndUnknownSecret_when_validate_then_convertedAndRejected() {
        // GIVEN
        Map<String, Object> settings = new HashMap<>(Map.of("host", "x", "port", 25L));
        settings.put("sandbox", "true");

        // WHEN
        SettingsValidator.Result result =
                SettingsValidator.validate(DESCRIPTOR, settings, Map.of("host", "x"));

        // THEN
        assertThat(result.settings()).containsEntry("sandbox", true);
        assertThat(result.violations())
                .extracting(SettingViolation::code)
                .containsExactly("NOT_ALLOWED");
    }
}
