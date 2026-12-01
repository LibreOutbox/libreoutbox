// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.engine;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Appends query parameters to a URI, keeping its existing query. Values are expanded as URI
 * variables, so they are strictly percent-encoded (a {@code +} in a state value stays a {@code +}).
 */
public final class QueryUris {
    private QueryUris() {}

    /** The URI with the parameters appended; null values are skipped. */
    public static String withQuery(String uri, Map<String, String> parameters) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(uri);
        Map<String, String> variables = new HashMap<>();
        int index = 0;

        for (Map.Entry<String, String> parameter : parameters.entrySet()) {
            if (parameter.getValue() != null) {
                String variable = "p" + index++;
                builder.queryParam(parameter.getKey(), "{" + variable + "}");
                variables.put(variable, parameter.getValue());
            }
        }

        return builder.encode().buildAndExpand(variables).toUriString();
    }

    /** Ordered parameters for {@link #withQuery}. */
    public static Map<String, String> parameters(String... keyValues) {
        Map<String, String> parameters = new LinkedHashMap<>();

        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            parameters.put(keyValues[i], keyValues[i + 1]);
        }

        return parameters;
    }
}
