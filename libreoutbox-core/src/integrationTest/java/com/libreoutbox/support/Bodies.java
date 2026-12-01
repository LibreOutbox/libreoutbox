// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import com.libreoutbox.common.json.Json;
import java.io.UnsupportedEncodingException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.test.web.servlet.ResultActions;

/** JSON request bodies (allowing null values) and response parsing for integration tests. */
public final class Bodies {
    private Bodies() {}

    /** A JSON object from alternating keys and values; values may be null. */
    public static String json(Object... keysAndValues) {
        return Json.write(map(keysAndValues));
    }

    public static Map<String, Object> map(Object... keysAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();

        for (int index = 0; index < keysAndValues.length; index += 2) {
            map.put((String) keysAndValues[index], keysAndValues[index + 1]);
        }

        return map;
    }

    public static Map<String, Object> read(ResultActions result)
            throws UnsupportedEncodingException {
        return Json.readMap(result.andReturn().getResponse().getContentAsString());
    }

    /** The {@code id} field of the response. */
    public static UUID id(ResultActions result) throws UnsupportedEncodingException {
        return UUID.fromString((String) read(result).get("id"));
    }
}
