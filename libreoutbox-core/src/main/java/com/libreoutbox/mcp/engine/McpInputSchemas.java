// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.mcp.engine;

import com.libreoutbox.contacts.validation.ContactEmail;
import com.libreoutbox.contacts.validation.EmailRules;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.core.annotation.AnnotatedElementUtils;

/**
 * Aligns a generated tool input schema with Bean Validation, so assistants see the same limits the
 * server enforces and can build valid arguments the first time.
 *
 * <ul>
 *   <li>{@code required} lists of nested objects: the schema generator marks every record component
 *       as required, but the request records shared with the REST API express required fields with
 *       {@code @NotNull}, {@code @NotBlank} or {@code @NotEmpty}; MCP clients validate arguments
 *       against the schema, so optional fields must not be listed.
 *   <li>Bounds: {@code @Min}, {@code @Max}, {@code @Positive}, {@code @PositiveOrZero},
 *       {@code @Size}, {@code @NotBlank}, {@code @NotEmpty}, {@code @Pattern} and {@code @Email}
 *       (also as meta-annotations of composed constraints such as {@code @ResourceKey}) and
 *       {@code @ContactEmail} become {@code minimum}, {@code maximum}, {@code minLength}, {@code
 *       maxLength}, {@code minItems}, {@code maxItems}, {@code pattern} and {@code format}. The
 *       patterns in use are simple character classes that mean the same in Java and ECMA-262.
 * </ul>
 *
 * Bean Validation still enforces the constraints on every call.
 */
final class McpInputSchemas {
    private static final String STRING = "string";
    private static final String ARRAY = "array";

    private McpInputSchemas() {}

    /** Refines the schema in place and returns it. */
    static Map<String, Object> refine(Map<String, Object> schema, Method method) {
        Map<String, Object> properties = map(schema.get("properties"));

        if (properties == null) {
            return schema;
        }

        for (Parameter parameter : method.getParameters()) {
            Map<String, Object> property = map(properties.get(parameter.getName()));
            constrain(property, parameter);
            refine(property, parameter.getParameterizedType());
        }

        return schema;
    }

    private static void refine(Map<String, Object> node, Type type) {
        if (node == null) {
            return;
        }

        if (type instanceof ParameterizedType parameterized
                && parameterized.getRawType() instanceof Class<?> raw
                && Collection.class.isAssignableFrom(raw)) {
            refine(map(node.get("items")), parameterized.getActualTypeArguments()[0]);

            return;
        }

        if (type instanceof Class<?> record && record.isRecord()) {
            refineRecord(node, record);
        }
    }

    private static void refineRecord(Map<String, Object> node, Class<?> record) {
        Map<String, Object> properties = map(node.get("properties"));

        if (properties == null) {
            return;
        }

        List<String> required =
                Arrays.stream(record.getRecordComponents())
                        .filter(McpInputSchemas::isRequired)
                        .map(RecordComponent::getName)
                        .toList();

        if (required.isEmpty()) {
            node.remove("required");
        } else {
            node.put("required", required);
        }

        for (RecordComponent component : record.getRecordComponents()) {
            Map<String, Object> property = map(properties.get(component.getName()));
            constrain(property, component.getAccessor());
            refine(property, component.getGenericType());
        }
    }

    /** Copies the Bean Validation bounds of a parameter or record accessor into its schema. */
    private static void constrain(Map<String, Object> node, AnnotatedElement element) {
        if (node == null) {
            return;
        }

        String type = type(node);
        Min min = AnnotatedElementUtils.findMergedAnnotation(element, Min.class);
        Max max = AnnotatedElementUtils.findMergedAnnotation(element, Max.class);
        Size size = AnnotatedElementUtils.findMergedAnnotation(element, Size.class);

        if (min != null) {
            node.putIfAbsent("minimum", min.value());
        }

        if (max != null) {
            node.putIfAbsent("maximum", max.value());
        }

        if (AnnotatedElementUtils.hasAnnotation(element, Positive.class)) {
            node.putIfAbsent("minimum", 1);
        }

        if (AnnotatedElementUtils.hasAnnotation(element, PositiveOrZero.class)) {
            node.putIfAbsent("minimum", 0);
        }

        if (STRING.equals(type)) {
            constrainText(node, element);
        }

        boolean nonEmpty =
                AnnotatedElementUtils.hasAnnotation(element, NotBlank.class)
                        || AnnotatedElementUtils.hasAnnotation(element, NotEmpty.class);
        String minKey = ARRAY.equals(type) ? "minItems" : "minLength";
        String maxKey = ARRAY.equals(type) ? "maxItems" : "maxLength";

        if (!STRING.equals(type) && !ARRAY.equals(type)) {
            return;
        }

        if (size != null && size.min() > 0) {
            node.putIfAbsent(minKey, size.min());
        } else if (nonEmpty) {
            node.putIfAbsent(minKey, 1);
        }

        if (size != null && size.max() < Integer.MAX_VALUE) {
            node.putIfAbsent(maxKey, size.max());
        }
    }

    /** Format and pattern of a text property. */
    private static void constrainText(Map<String, Object> node, AnnotatedElement element) {
        Pattern pattern = AnnotatedElementUtils.findMergedAnnotation(element, Pattern.class);

        if (AnnotatedElementUtils.hasAnnotation(element, Email.class)
                || AnnotatedElementUtils.hasAnnotation(element, ContactEmail.class)) {
            node.putIfAbsent("format", "email");
            node.putIfAbsent("maxLength", EmailRules.MAX_LENGTH);
        }

        if (pattern != null) {
            // Bean Validation matches the whole value; a JSON Schema pattern matches anywhere.
            node.putIfAbsent("pattern", "^(?:" + pattern.regexp() + ")$");
        }
    }

    /**
     * The JSON type of a schema node; for a union such as {@code ["string","null"]} the non-null
     * one.
     */
    private static String type(Map<String, Object> node) {
        Object type = node.get("type");

        if (type instanceof List<?> types) {
            return types.stream()
                    .map(String::valueOf)
                    .filter(t -> !"null".equals(t))
                    .findFirst()
                    .orElse(null);
        }

        return type == null ? null : type.toString();
    }

    /**
     * Bean Validation constraints do not target record components, so Java propagates them to the
     * accessor (and the field); the accessor carries them in every case.
     */
    private static boolean isRequired(RecordComponent component) {
        Method accessor = component.getAccessor();

        return accessor.isAnnotationPresent(NotNull.class)
                || accessor.isAnnotationPresent(NotBlank.class)
                || accessor.isAnnotationPresent(NotEmpty.class);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }
}
