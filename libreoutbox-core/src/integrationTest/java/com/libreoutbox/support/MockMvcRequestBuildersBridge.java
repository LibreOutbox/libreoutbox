// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.support;

import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Static request builders, named to avoid clashing with the Session record's methods. */
final class MockMvcRequestBuildersBridge {
    private MockMvcRequestBuildersBridge() {}

    static MockHttpServletRequestBuilder get(String path, Object... variables) {
        return MockMvcRequestBuilders.get(path, variables);
    }

    static MockHttpServletRequestBuilder post(String path, Object... variables) {
        return MockMvcRequestBuilders.post(path, variables);
    }

    static MockHttpServletRequestBuilder patch(String path, Object... variables) {
        return MockMvcRequestBuilders.patch(path, variables);
    }

    static MockHttpServletRequestBuilder put(String path, Object... variables) {
        return MockMvcRequestBuilders.put(path, variables);
    }

    static MockHttpServletRequestBuilder delete(String path, Object... variables) {
        return MockMvcRequestBuilders.delete(path, variables);
    }
}
