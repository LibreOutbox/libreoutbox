// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RecordNullabilityModelConverterTest {
    record Child(String name) {}

    record Sample(
            String id,
            @Nullable String note,
            @JsonProperty("is_default") boolean isDefault,
            @Nullable Child child,
            Child owner,
            @Nullable List<String> tags,
            @Nullable Instant endedAt) {}

    record Wrapper(@JsonUnwrapped Child child, @Nullable Map<String, Object> extra) {}

    record SampleRequest(@NotNull String name, String optional) {}

    @Test
    void given_record_when_resolved_then_onlyNonNullableComponentsAreRequired() {
        // WHEN
        Schema<?> sample = model(Sample.class);

        // THEN
        assertThat(sample.getRequired()).containsExactly("id", "is_default", "owner");
    }

    @ParameterizedTest
    @ValueSource(strings = {"note", "tags", "endedAt"})
    void given_nullableInlineComponent_when_resolved_then_typeIncludesNull(String property) {
        // WHEN
        Schema<?> sample = model(Sample.class);

        // THEN
        assertThat(property(sample, property).getTypes()).contains("null");
    }

    @Test
    void given_nullableReference_when_resolved_then_oneOfReferenceOrNull() {
        // WHEN
        Schema<?> child = property(model(Sample.class), "child");

        // THEN
        assertThat(child.get$ref()).isNull();
        assertThat(child.getOneOf()).hasSize(2);
        assertThat(oneOf(child, 0).get$ref()).isEqualTo("#/components/schemas/Child");
        assertThat(oneOf(child, 1).getTypes()).containsExactly("null");
    }

    @Test
    void given_requiredComponents_when_resolved_then_typeExcludesNull() {
        // WHEN
        Schema<?> sample = model(Sample.class);

        // THEN
        assertThat(property(sample, "id").getTypes()).doesNotContain("null");
        assertThat(property(sample, "owner").get$ref()).isNotNull();
    }

    @Test
    void given_unwrappedComponent_when_resolved_then_innerComponentsFollowTheConvention() {
        // WHEN
        Schema<?> wrapper = model(Wrapper.class);

        // THEN
        assertThat(wrapper.getRequired()).containsExactly("name");
        assertThat(property(wrapper, "extra").getTypes()).contains("null");
    }

    @Test
    void given_requestRecord_when_resolved_then_beanValidationDecidesRequired() {
        // WHEN
        Schema<?> request = model(SampleRequest.class);

        // THEN
        assertThat(request.getRequired()).containsExactly("name");
        assertThat(property(request, "optional").getTypes()).doesNotContain("null");
    }

    @Test
    void given_sameRecordResolvedTwice_when_resolved_then_resultIsUnchanged() {
        // GIVEN
        ModelConverters converters = converters();
        converters.addConverter(new RecordNullabilityModelConverter());

        // WHEN
        Schema<?> sample = (Schema<?>) converters.readAll(Sample.class).get("Sample");

        // THEN
        assertThat(sample.getRequired()).containsExactly("id", "is_default", "owner");
        assertThat(property(sample, "child").getOneOf()).hasSize(2);
    }

    @Test
    void given_types_when_appliesTo_then_onlyProjectRecordsThatAreNotRequests() {
        // WHEN
        boolean response = RecordNullabilityModelConverter.appliesTo(Sample.class);
        boolean request = RecordNullabilityModelConverter.appliesTo(SampleRequest.class);
        boolean foreign = RecordNullabilityModelConverter.appliesTo(String.class);

        // THEN
        assertThat(response).isTrue();
        assertThat(request).isFalse();
        assertThat(foreign).isFalse();
    }

    private static Schema<?> model(Class<?> type) {
        return converters().readAll(type).get(type.getSimpleName());
    }

    private static Schema<?> property(Schema<?> model, String name) {
        return model.getProperties().get(name);
    }

    private static Schema<?> oneOf(Schema<?> schema, int index) {
        return schema.getOneOf().get(index);
    }

    private static ModelConverters converters() {
        ModelConverters converters = new ModelConverters(true);
        converters.addConverter(new RecordNullabilityModelConverter());

        return converters;
    }
}
