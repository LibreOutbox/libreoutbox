// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.validation;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.templates.model.TemplateCategory;
import com.libreoutbox.templates.model.TemplateContent;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * LibreOutbox's own rules for valid template content, checked against the variables the renderer
 * reports (resolved through partials and layouts): marketing templates must contain the unsubscribe
 * link.
 */
@Component
public class TemplateContentValidator {
    public static final String UNSUBSCRIBE_VARIABLE = "unsubscribeUrl";

    /** The rule violations, empty when the content is acceptable. */
    public List<FieldErrorResponse> check(TemplateContent content, List<String> variables) {
        List<FieldErrorResponse> errors = new ArrayList<>();

        if (content.category() == TemplateCategory.MARKETING
                && !variables.contains(UNSUBSCRIBE_VARIABLE)) {
            errors.add(
                    new FieldErrorResponse(
                            "html",
                            "UNSUBSCRIBE_URL_REQUIRED",
                            "marketing templates must contain {{unsubscribeUrl}}"));
        }

        return errors;
    }
}
