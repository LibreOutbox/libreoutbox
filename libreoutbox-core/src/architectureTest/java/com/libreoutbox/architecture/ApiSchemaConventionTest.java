// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;

import com.libreoutbox.common.api.RecordNullabilityModelConverter;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.io.File;
import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Guards the required/nullable convention of response records ({@link
 * RecordNullabilityModelConverter}): JSpecify {@code @Nullable} is the only way to document an
 * optional response field.
 */
class ApiSchemaConventionTest {
    private static final Pattern MENTIONS_NULL = Pattern.compile("\\bnull\\b");

    private static JavaClasses main;

    @BeforeAll
    static void importClasses() {
        String paths = System.getProperty("architecture.mainClasses");
        main =
                new ClassFileImporter()
                        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_JARS)
                        .importPaths(
                                Arrays.stream(paths.split(File.pathSeparator, -1))
                                        .filter(path -> !path.isBlank())
                                        .map(Path::of)
                                        .filter(path -> path.toFile().exists())
                                        .toList());
    }

    @Test
    void given_responseRecords_when_checkingSchemaAnnotations_then_nullableIsTheOnlyConvention() {
        // GIVEN
        var rule =
                classes()
                        .that(areResponseRecords())
                        .should(
                                haveNoComponent(
                                        "with @Schema requiredMode or nullable",
                                        (record, component) -> {
                                            Schema schema = schema(component);

                                            return schema != null
                                                    && (schema.requiredMode()
                                                                    != Schema.RequiredMode.AUTO
                                                            || schema.nullable());
                                        }))
                        .because("@Nullable alone decides whether a response field is required");

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_responseRecords_when_checkingNullableComponents_then_noneIsAlsoMandatory() {
        // GIVEN
        var rule =
                classes()
                        .that(areResponseRecords())
                        .should(
                                haveNoComponent(
                                        "that is @Nullable and @NotNull, @NotBlank or @NotEmpty",
                                        (record, component) ->
                                                RecordNullabilityModelConverter.isNullable(
                                                                component)
                                                        && isMandatory(component)))
                        .because("a field cannot be both optional and required");

        // WHEN
        // THEN
        rule.check(main);
    }

    @Test
    void given_responseRecords_when_descriptionMentionsNull_then_componentIsNullable() {
        // GIVEN
        var rule =
                classes()
                        .that(areResponseRecords())
                        .should(
                                haveNoComponent(
                                        "described as possibly null without @Nullable",
                                        (record, component) -> {
                                            Schema schema = schema(component);

                                            return schema != null
                                                    && MENTIONS_NULL
                                                            .matcher(schema.description())
                                                            .find()
                                                    && !RecordNullabilityModelConverter.isNullable(
                                                            component);
                                        }))
                        .because("the OpenAPI document must match the described behaviour");

        // WHEN
        // THEN
        rule.check(main);
    }

    private static DescribedPredicate<JavaClass> areResponseRecords() {
        return DescribedPredicate.describe(
                "records documented as API responses",
                javaClass ->
                        javaClass.isRecord()
                                && RecordNullabilityModelConverter.appliesTo(javaClass.reflect()));
    }

    private static ArchCondition<JavaClass> haveNoComponent(
            String description, BiPredicate<Class<?>, RecordComponent> violation) {
        return new ArchCondition<>("have no component " + description) {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                Class<?> record = javaClass.reflect();

                for (RecordComponent component : record.getRecordComponents()) {
                    if (violation.test(record, component)) {
                        events.add(
                                SimpleConditionEvent.violated(
                                        javaClass,
                                        record.getName()
                                                + "."
                                                + component.getName()
                                                + " "
                                                + description));
                    }
                }
            }
        };
    }

    private static Schema schema(RecordComponent component) {
        return component.getAccessor().getAnnotation(Schema.class);
    }

    private static boolean isMandatory(RecordComponent component) {
        return component.getAccessor().isAnnotationPresent(NotNull.class)
                || component.getAccessor().isAnnotationPresent(NotBlank.class)
                || component.getAccessor().isAnnotationPresent(NotEmpty.class);
    }
}
