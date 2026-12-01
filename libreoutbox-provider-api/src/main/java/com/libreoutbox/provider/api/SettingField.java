// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * One setting of a provider's connections. Secret settings (passwords, API keys, webhook tokens)
 * are stored encrypted, are write-only in the API and are only ever handed to the provider.
 *
 * @param name the key in the settings object, in camelCase
 * @param label a human-readable label
 * @param type the value type
 * @param required whether a value must be present
 * @param secret whether the value is a secret (only {@link SettingType#STRING})
 * @param maxLength the maximum length of text values
 * @param min the minimum of integers, or {@code null}
 * @param max the maximum of integers, or {@code null}
 * @param allowedValues the values of an {@link SettingType#ENUM}
 * @param defaultValue the value used when none is given, or {@code null}
 * @param description help text, or {@code null}
 */
public record SettingField(
        String name,
        String label,
        SettingType type,
        boolean required,
        boolean secret,
        int maxLength,
        Long min,
        Long max,
        List<String> allowedValues,
        Object defaultValue,
        String description) {
    private static final Pattern NAME = Pattern.compile("[a-z][A-Za-z0-9]{0,63}");

    /** Text values are bounded even when a provider does not say otherwise. */
    public static final int DEFAULT_MAX_LENGTH = 1024;

    public SettingField {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(type, "type");

        if (!NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Invalid setting name: " + name);
        }

        if (secret && type != SettingType.STRING) {
            throw new IllegalArgumentException("Only STRING settings can be secret: " + name);
        }

        if (type == SettingType.ENUM && (allowedValues == null || allowedValues.isEmpty())) {
            throw new IllegalArgumentException("ENUM settings need allowed values: " + name);
        }

        allowedValues = allowedValues == null ? List.of() : List.copyOf(allowedValues);
        maxLength = maxLength <= 0 ? DEFAULT_MAX_LENGTH : maxLength;
    }

    public static Builder builder(String name, String label, SettingType type) {
        return new Builder(name, label, type);
    }

    /** Builds a {@link SettingField}; everything but name, label and type is optional. */
    public static final class Builder {
        private final String name;
        private final String label;
        private final SettingType type;
        private boolean required;
        private boolean secret;
        private int maxLength;
        private Long min;
        private Long max;
        private List<String> allowedValues;
        private Object defaultValue;
        private String description;

        private Builder(String name, String label, SettingType type) {
            this.name = name;
            this.label = label;
            this.type = type;
        }

        public Builder required() {
            this.required = true;

            return this;
        }

        public Builder secret() {
            this.secret = true;

            return this;
        }

        public Builder maxLength(int maxLength) {
            this.maxLength = maxLength;

            return this;
        }

        public Builder range(long min, long max) {
            this.min = min;
            this.max = max;

            return this;
        }

        public Builder allowedValues(List<String> allowedValues) {
            this.allowedValues = allowedValues;

            return this;
        }

        public Builder defaultValue(Object defaultValue) {
            this.defaultValue = defaultValue;

            return this;
        }

        public Builder description(String description) {
            this.description = description;

            return this;
        }

        public SettingField build() {
            return new SettingField(
                    name,
                    label,
                    type,
                    required,
                    secret,
                    maxLength,
                    min,
                    max,
                    allowedValues,
                    defaultValue,
                    description);
        }
    }
}
