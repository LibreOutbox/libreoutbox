// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import com.libreoutbox.common.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The opaque cursor of lists paged in ascending id order (audience members, campaign recipients):
 * the id of the last returned element, URL-safe base64 encoded. Like {@link KeysetCursor}, it
 * carries no workspace and only moves the position inside the caller's own data.
 */
public final class IdCursor {
    private static final int MAX_LENGTH = 100;

    private IdCursor() {}

    public static String encode(UUID id) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(id.toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * The id after which the page starts, or {@code null} for the first page.
     *
     * @throws ApiException {@code VALIDATION_FAILED} on field {@code cursor} when it is malformed
     */
    public static @Nullable UUID parse(@Nullable String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }

        try {
            if (cursor.length() > MAX_LENGTH) {
                throw new IllegalArgumentException("too long");
            }

            return UUID.fromString(
                    new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException exception) {
            throw ApiException.invalidField("cursor", "INVALID", "is not a valid cursor");
        }
    }
}
