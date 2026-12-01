// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.validation;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.json.JsonLimits;
import com.libreoutbox.common.predicate.PredicateValidator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Validates audience definitions: predicates that may only read {@code contact.*}. */
public final class AudienceDefinitions {
    private static final Set<String> READABLE = Set.of("contact");
    private static final String FIELD = "definition";

    private AudienceDefinitions() {}

    /** Fails with one field error per problem when the definition is invalid. */
    public static void requireValid(Map<String, Object> definition) {
        String size = JsonLimits.violation(definition);

        if (size != null) {
            throw ApiException.invalidField(FIELD, "INVALID", size);
        }

        List<String> problems = PredicateValidator.validate(definition, READABLE);

        if (!problems.isEmpty()) {
            throw new ApiException(
                    ErrorCode.VALIDATION_FAILED,
                    ErrorCode.VALIDATION_FAILED.defaultMessage(),
                    problems.stream()
                            .map(problem -> new FieldErrorResponse(FIELD, "INVALID", problem))
                            .toList());
        }
    }
}
