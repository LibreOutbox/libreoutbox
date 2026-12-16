// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Static facts about a provider: its type key, a display name, the settings of its connections and
 * what it supports.
 *
 * <p>The {@code validateSettings} callback supplies runtime behavior. Equality, hashing and string
 * output exclude it.
 *
 * @param type the connection type key: upper case letters, digits and underscores, starting with a
 *     letter, at most 20 characters (stored with every connection, so it must never change)
 * @param displayName a human-readable name for dashboards
 * @param settings the connection settings, secret ones included
 * @param maxBatchSize the largest batch {@link EmailProvider#send} accepts (1 to 10,000)
 * @param deliveryFeedback whether the provider reports deliveries later through feedback; when
 *     {@code false}, LibreOutbox counts a successful submission as delivered
 * @param engagementFeedback whether the provider can track opens and clicks itself and reports them
 *     through feedback; only then can a connection choose the provider as its tracking source
 *     (otherwise LibreOutbox tracks)
 * @param defaultProviderTracking whether new connections default to provider tracking
 * @param validateSettings cross-field validation of normalized non-secret settings
 * @param developmentOnly whether the provider only exists for local development (never offer it in
 *     production)
 */
public record ProviderDescriptor(
        String type,
        String displayName,
        List<SettingField> settings,
        int maxBatchSize,
        boolean deliveryFeedback,
        boolean engagementFeedback,
        boolean developmentOnly,
        boolean defaultProviderTracking,
        Function<Map<String, Object>, List<SettingViolation>> validateSettings) {
    @Override
    public boolean equals(Object obj) {
        return obj instanceof ProviderDescriptor other
                && Objects.equals(type, other.type)
                && Objects.equals(displayName, other.displayName)
                && Objects.equals(settings, other.settings)
                && maxBatchSize == other.maxBatchSize
                && deliveryFeedback == other.deliveryFeedback
                && engagementFeedback == other.engagementFeedback
                && developmentOnly == other.developmentOnly
                && defaultProviderTracking == other.defaultProviderTracking;
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                type,
                displayName,
                settings,
                maxBatchSize,
                deliveryFeedback,
                engagementFeedback,
                developmentOnly,
                defaultProviderTracking);
    }

    @Override
    public String toString() {
        return "ProviderDescriptor[type=" + type + ", displayName=" + displayName + "]";
    }

    public ProviderDescriptor(
            String type,
            String displayName,
            List<SettingField> settings,
            int maxBatchSize,
            boolean deliveryFeedback,
            boolean engagementFeedback,
            boolean developmentOnly) {
        this(
                type,
                displayName,
                settings,
                maxBatchSize,
                deliveryFeedback,
                engagementFeedback,
                developmentOnly,
                false,
                ignored -> List.of());
    }

    /** Pattern of {@link #type()}. */
    public static final Pattern TYPE = Pattern.compile("[A-Z][A-Z0-9_]{0,19}");

    public static final int MAX_BATCH_SIZE = 10_000;

    public ProviderDescriptor {
        Objects.requireNonNull(validateSettings);
        if (defaultProviderTracking && !engagementFeedback) {
            throw new IllegalArgumentException("Provider tracking requires engagement feedback");
        }
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(displayName, "displayName");

        if (!TYPE.matcher(type).matches()) {
            throw new IllegalArgumentException("Invalid provider type: " + type);
        }

        if (maxBatchSize < 1 || maxBatchSize > MAX_BATCH_SIZE) {
            throw new IllegalArgumentException("maxBatchSize must be between 1 and 10000");
        }

        settings = List.copyOf(settings);
        requireUniqueNames(settings);
    }

    /** The setting with the given name. */
    public Optional<SettingField> setting(String name) {
        return settings.stream().filter(field -> field.name().equals(name)).findFirst();
    }

    private static void requireUniqueNames(List<SettingField> settings) {
        Set<String> names = new HashSet<>();

        for (SettingField field : settings) {
            if (!names.add(field.name())) {
                throw new IllegalArgumentException("Duplicate setting: " + field.name());
            }
        }
    }
}
