// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.contract;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.libreoutbox.support.IntegrationTest;
import org.junit.jupiter.api.Test;

/** The served OpenAPI document states which response fields are required and which are nullable. */
class OpenApiSchemaIntegrationTest extends IntegrationTest {
    private static final String SCHEMAS = "$.components.schemas.";

    @Test
    void given_responseRecord_when_documented_then_nonNullableFieldsAreRequired() throws Exception {
        // WHEN
        var result = mvc.perform(get("/internal/openapi"));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(
                        jsonPath(SCHEMAS + "ProviderResponse.required")
                                .value(hasItems("id", "name", "default", "createdAt", "updatedAt")))
                .andExpect(
                        jsonPath(SCHEMAS + "ProviderResponse.required")
                                .value(not(hasItem("fromName"))))
                .andExpect(
                        jsonPath(SCHEMAS + "ProviderResponse.properties.fromName.type")
                                .value(contains("string", "null")))
                .andExpect(
                        jsonPath(SCHEMAS + "ProviderResponse.properties.smtp.oneOf[1].type")
                                .value("null"))
                .andExpect(
                        jsonPath(SCHEMAS + "PageResponseContactResponse.required")
                                .value(hasItems("items", "page")))
                .andExpect(
                        jsonPath(SCHEMAS + "PageMetadata.required")
                                .value(hasItems("size", "hasNext")))
                .andExpect(
                        jsonPath(SCHEMAS + "PageMetadata.required")
                                .value(not(hasItem("nextCursor"))));
    }

    @Test
    void given_omittedEmptyFields_when_documented_then_theyAreNotRequired() throws Exception {
        // WHEN
        var result = mvc.perform(get("/internal/openapi"));

        // THEN
        result.andExpect(
                        jsonPath(SCHEMAS + "ErrorResponse.required")
                                .value(contains("error", "timestamp")))
                .andExpect(
                        jsonPath(SCHEMAS + "ErrorDetail.required")
                                .value(contains("code", "message")))
                .andExpect(jsonPath(SCHEMAS + "StepDefinition.required").value(contains("type")));
    }

    @Test
    void given_unwrappedResponse_when_documented_then_innerFieldsAreRequired() throws Exception {
        // WHEN
        var result = mvc.perform(get("/internal/openapi"));

        // THEN
        result.andExpect(
                        jsonPath(SCHEMAS + "MessageDetailResponse.required")
                                .value(hasItems("id", "status", "deliveryAttempts", "events")))
                .andExpect(
                        jsonPath(SCHEMAS + "MessageDetailResponse.required")
                                .value(not(hasItem("sentAt"))));
    }

    @Test
    void given_requestRecord_when_documented_then_validationDecidesRequired() throws Exception {
        // WHEN
        var result = mvc.perform(get("/internal/openapi"));

        // THEN
        result.andExpect(
                jsonPath(SCHEMAS + "CreateContactRequest.required").value(contains("email")));
    }
}
