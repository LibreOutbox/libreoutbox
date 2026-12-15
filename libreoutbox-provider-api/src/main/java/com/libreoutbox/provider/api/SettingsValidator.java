// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Validates and normalizes connection settings against a provider's {@link SettingField}s: applies
 * defaults, trims text, lower-cases host names, converts numbers and booleans, and reports every
 * violation at once. Values never appear in violation messages because some are secrets.
 */
public final class SettingsValidator {
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final Pattern HOSTNAME = Pattern.compile("[a-z0-9._:\\[\\]-]{1,253}");
    private static final Pattern INTEGER = Pattern.compile("-?\\d{1,18}");

    private SettingsValidator() {}

    /**
     * The normalized settings and secrets with every violation.
     *
     * @param settings the non-secret values by name
     * @param secrets the secret values by name
     */
    public static Result validate(
            ProviderDescriptor descriptor, Map<String, ?> settings, Map<String, String> secrets) {
        List<SettingViolation> violations = new ArrayList<>();
        Map<String, Object> normalizedSettings = new LinkedHashMap<>();
        Map<String, String> normalizedSecrets = new LinkedHashMap<>();
        rejectUnknown(descriptor, settings, false, violations);
        rejectUnknown(descriptor, secrets, true, violations);

        for (SettingField field : descriptor.settings()) {
            Object raw = field.secret() ? secrets.get(field.name()) : settings.get(field.name());
            Object value = normalize(field, raw == null ? field.defaultValue() : raw, violations);

            if (value == null) {
                if (field.required()) {
                    violations.add(violation(field, "REQUIRED", "is required"));
                }
            } else if (field.secret()) {
                normalizedSecrets.put(field.name(), (String) value);
            } else {
                normalizedSettings.put(field.name(), value);
            }
        }

        if (violations.isEmpty()) {
            violations.addAll(descriptor.validateSettings().apply(Map.copyOf(normalizedSettings)));
        }

        return new Result(normalizedSettings, normalizedSecrets, violations);
    }

    private static void rejectUnknown(
            ProviderDescriptor descriptor,
            Map<String, ?> values,
            boolean secret,
            List<SettingViolation> violations) {
        for (String name : values.keySet()) {
            boolean known =
                    descriptor.setting(name).filter(field -> field.secret() == secret).isPresent();

            if (!known) {
                violations.add(new SettingViolation(name, "NOT_ALLOWED", "is not a setting"));
            }
        }
    }

    private static Object normalize(
            SettingField field, Object raw, List<SettingViolation> violations) {
        if (raw == null || (raw instanceof String text && text.isBlank())) {
            return null;
        }

        return switch (field.type()) {
            case STRING -> text(field, raw, violations);
            case HOSTNAME -> hostname(field, raw, violations);
            case INTEGER -> integer(field, raw, violations);
            case BOOLEAN -> bool(field, raw, violations);
            case ENUM -> enumeration(field, raw, violations);
        };
    }

    private static String text(SettingField field, Object raw, List<SettingViolation> violations) {
        if (!(raw instanceof String value)) {
            addInvalid(field, violations);

            return null;
        }

        String text = field.secret() ? value : value.trim();

        if (text.length() > field.maxLength()) {
            violations.add(
                    violation(field, "LENGTH", "must be at most " + field.maxLength() + " long"));

            return null;
        }

        if (CONTROL.matcher(text).find()) {
            violations.add(violation(field, "INVALID", "must not contain control characters"));

            return null;
        }

        return text;
    }

    private static String hostname(
            SettingField field, Object raw, List<SettingViolation> violations) {
        String text = text(field, raw, violations);

        if (text == null) {
            return null;
        }

        String host = text.toLowerCase(Locale.ROOT);

        if (HOSTNAME.matcher(host).matches()) {
            return host;
        }

        addInvalid(field, violations);

        return null;
    }

    private static Long integer(SettingField field, Object raw, List<SettingViolation> violations) {
        Long value = toLong(raw);

        if (value == null) {
            addInvalid(field, violations);

            return null;
        }

        boolean belowMin = field.min() != null && value < field.min();
        boolean aboveMax = field.max() != null && value > field.max();

        if (belowMin || aboveMax) {
            violations.add(
                    violation(
                            field,
                            "RANGE",
                            "must be between " + field.min() + " and " + field.max()));

            return null;
        }

        return value;
    }

    private static Long toLong(Object raw) {
        if (raw instanceof Integer || raw instanceof Long || raw instanceof Short) {
            return ((Number) raw).longValue();
        }

        if (raw instanceof Number number
                && number.doubleValue() == Math.rint(number.doubleValue())) {
            return number.longValue();
        }

        if (raw instanceof String text && INTEGER.matcher(text.trim()).matches()) {
            return Long.parseLong(text.trim());
        }

        return null;
    }

    private static Boolean bool(SettingField field, Object raw, List<SettingViolation> violations) {
        if (raw instanceof Boolean value) {
            return value;
        }

        if ("true".equals(raw) || "false".equals(raw)) {
            return Boolean.valueOf((String) raw);
        }

        addInvalid(field, violations);

        return null;
    }

    private static String enumeration(
            SettingField field, Object raw, List<SettingViolation> violations) {
        if (raw instanceof String value && field.allowedValues().contains(value.trim())) {
            return value.trim();
        }

        violations.add(violation(field, "INVALID", "must be one of " + field.allowedValues()));

        return null;
    }

    private static void addInvalid(SettingField field, List<SettingViolation> violations) {
        violations.add(violation(field, "INVALID", "has an invalid value"));
    }

    private static SettingViolation violation(SettingField field, String code, String message) {
        return new SettingViolation(field.name(), code, message);
    }

    /**
     * Normalized values and violations.
     *
     * @param settings normalized non-secret values (integers as {@link Long})
     * @param secrets normalized secret values
     * @param violations every violation, empty when the settings are valid
     */
    public record Result(
            Map<String, Object> settings,
            Map<String, String> secrets,
            List<SettingViolation> violations) {
        public Result {
            settings = Map.copyOf(settings);
            secrets = Map.copyOf(secrets);
            violations = List.copyOf(violations);
        }

        public boolean valid() {
            return violations.isEmpty();
        }

        /** Hides secret values. */
        @Override
        public String toString() {
            return "Result[settings="
                    + settings
                    + ", secrets="
                    + secrets.keySet()
                    + ", violations="
                    + violations
                    + "]";
        }
    }
}
