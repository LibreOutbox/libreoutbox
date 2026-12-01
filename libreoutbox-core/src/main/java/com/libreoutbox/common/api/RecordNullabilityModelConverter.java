// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JavaType;

/**
 * Documents which response fields are always present, from one convention: a component of a
 * LibreOutbox record is {@code required} unless its type is annotated with JSpecify's {@link
 * Nullable}, which makes it optional and nullable ({@code type: [..., "null"]}, or {@code oneOf}
 * with {@code null} for references). Generated clients can therefore rely on every required field.
 *
 * <p>Request records (names ending in {@code Request}) keep springdoc's behaviour, where Bean
 * Validation ({@code @NotNull}, {@code @NotBlank}, ...) decides what is required. Records used in
 * both directions (such as sequence definitions) follow this convention, so they describe the form
 * the server returns.
 */
public class RecordNullabilityModelConverter implements ModelConverter {
    private static final String PACKAGE = "com.libreoutbox.";
    private static final String REQUEST_SUFFIX = "Request";
    private static final String NULL_TYPE = "null";
    private static final String REF_PREFIX = "#/components/schemas/";

    @Override
    public @Nullable Schema<?> resolve(
            AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        if (!chain.hasNext()) {
            return null;
        }

        Schema<?> schema = chain.next().resolve(type, context, chain);
        Class<?> raw = rawClass(type.getType());

        if (schema == null || raw == null || !appliesTo(raw)) {
            return schema;
        }

        Schema<?> model = model(schema, context);

        if (model != null && model.getProperties() != null) {
            List<String> required = new ArrayList<>();
            describe(raw, model, required);
            model.setRequired(required.isEmpty() ? null : required);
        }

        return schema;
    }

    /** Whether the convention applies: LibreOutbox records that are not request bodies. */
    public static boolean appliesTo(Class<?> type) {
        return type.isRecord()
                && type.getName().startsWith(PACKAGE)
                && !type.getSimpleName().endsWith(REQUEST_SUFFIX);
    }

    /** Whether a record component is documented as optional and nullable. */
    public static boolean isNullable(RecordComponent component) {
        return component.getAnnotatedType().isAnnotationPresent(Nullable.class);
    }

    // Swagger's model API exposes properties as a map of raw schemas.
    @SuppressWarnings("rawtypes")
    private static void describe(Class<?> record, Schema<?> model, List<String> required) {
        Map<String, Schema> properties = model.getProperties();

        for (RecordComponent component : record.getRecordComponents()) {
            if (component.getAccessor().isAnnotationPresent(JsonUnwrapped.class)) {
                describe(component.getType(), model, required);

                continue;
            }

            String name = jsonName(component);
            Schema<?> property = properties.get(name);

            if (property == null) {
                continue;
            }

            if (isNullable(component)) {
                properties.put(name, nullable(property));
            } else {
                required.add(name);
            }
        }
    }

    private static String jsonName(RecordComponent component) {
        JsonProperty property = component.getAccessor().getAnnotation(JsonProperty.class);

        return property == null || property.value().isEmpty()
                ? component.getName()
                : property.value();
    }

    /** Adds {@code null} to the property's types; references are wrapped in {@code oneOf}. */
    private static Schema<?> nullable(Schema<?> property) {
        if (property.get$ref() != null) {
            return new JsonSchema()
                    .addOneOfItem(new JsonSchema().$ref(property.get$ref()))
                    .addOneOfItem(new JsonSchema().typesItem(NULL_TYPE))
                    .description(property.getDescription());
        }

        Set<String> types =
                property.getTypes() == null
                        ? new LinkedHashSet<>()
                        : new LinkedHashSet<>(property.getTypes());

        if (types.isEmpty() && property.getType() != null) {
            types.add(property.getType());
        }

        if (types.isEmpty()) {
            return property;
        }

        types.add(NULL_TYPE);
        property.setTypes(types);

        return property;
    }

    private static @Nullable Schema<?> model(Schema<?> schema, ModelConverterContext context) {
        String ref = schema.get$ref();

        if (ref == null) {
            return schema;
        }

        String name = ref.startsWith(REF_PREFIX) ? ref.substring(REF_PREFIX.length()) : ref;

        return context.getDefinedModels().get(name);
    }

    private static @Nullable Class<?> rawClass(@Nullable Type type) {
        return switch (type) {
            case Class<?> clazz -> clazz;
            case ParameterizedType parameterized
                    when parameterized.getRawType() instanceof Class<?> clazz ->
                    clazz;
            case JavaType javaType -> javaType.getRawClass();
            case null, default -> null;
        };
    }
}
