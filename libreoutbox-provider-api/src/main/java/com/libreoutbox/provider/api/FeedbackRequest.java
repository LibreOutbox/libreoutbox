// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.provider.api;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * One webhook call as received: the headers by lower-case name and the raw body (already
 * size-limited by LibreOutbox). {@link #toString()} never includes the body or header values.
 */
public final class FeedbackRequest {
    private final Map<String, List<String>> headers;
    private final byte[] body;

    public FeedbackRequest(Map<String, List<String>> headers, byte[] body) {
        this.headers =
                headers.entrySet().stream()
                        .collect(
                                Collectors.toUnmodifiableMap(
                                        entry -> entry.getKey().toLowerCase(Locale.ROOT),
                                        entry -> List.copyOf(entry.getValue()),
                                        (first, second) -> first));
        this.body = body.clone();
    }

    /** The first value of a header (case-insensitive name). */
    public Optional<String> header(String name) {
        List<String> values = headers.get(name.toLowerCase(Locale.ROOT));

        return values == null || values.isEmpty() ? Optional.empty() : Optional.of(values.get(0));
    }

    /** A copy of the raw body. */
    public byte[] body() {
        return body.clone();
    }

    @Override
    public String toString() {
        return "FeedbackRequest[headers=" + headers.keySet() + ", bytes=" + body.length + "]";
    }
}
