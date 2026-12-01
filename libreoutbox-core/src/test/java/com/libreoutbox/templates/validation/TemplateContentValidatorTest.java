// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateContent;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TemplateContentValidatorTest {
    private final TemplateContentValidator validator = new TemplateContentValidator();

    @ParameterizedTest
    @CsvSource({
        "MARKETING, contact.email, 1",
        "MARKETING, unsubscribeUrl, 0",
        "TRANSACTIONAL, contact.email, 0"
    })
    void given_categoryAndVariables_when_check_then_marketingNeedsTheUnsubscribeLink(
            TemplateCategory category, String variable, int errors) {
        // GIVEN
        TemplateContent content = new TemplateContent(category, "s", null, "<p>h</p>", null);

        // WHEN
        List<FieldErrorResponse> result = validator.check(content, List.of(variable));

        // THEN
        assertThat(result).hasSize(errors);
        assertThat(result).allMatch(error -> error.code().equals("UNSUBSCRIBE_URL_REQUIRED"));
    }
}
