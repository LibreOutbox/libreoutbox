// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.api;

import com.libreoutbox.common.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * The position after the last element of a keyset page ordered newest first by a timestamp and then
 * by id: {@code (at, id)}. Keyset paging reads each page with an index range scan, however deep the
 * client pages, and needs no {@code count(*)}; it is used for tables that grow with sending volume
 * (messages, events, timelines). The cursor is opaque to clients (URL-safe base64); it carries no
 * workspace, so a tampered cursor can only move the position inside the caller's own workspace.
 *
 * @param at the timestamp of the last element
 * @param id the id of the last element
 */
public record KeysetCursor(Instant at, UUID id) {
    private static final int MAX_LENGTH = 200;
    private static final String SEPARATOR = "_";

    /** Newest first by the timestamp, then by id. */
    public static Sort newestFirst(String timestampProperty) {
        return Sort.by(Sort.Direction.DESC, timestampProperty, "id");
    }

    /**
     * Parses a client's cursor.
     *
     * @throws ApiException {@code VALIDATION_FAILED} on field {@code cursor} when it is malformed
     */
    public static KeysetCursor parse(String cursor) {
        try {
            if (cursor.length() > MAX_LENGTH) {
                throw new IllegalArgumentException("too long");
            }

            String decoded =
                    new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = decoded.split(SEPARATOR, -1);

            if (parts.length != 3) {
                throw new IllegalArgumentException("parts");
            }

            Instant at =
                    Instant.ofEpochSecond(Long.parseLong(parts[0]), Integer.parseInt(parts[1]));

            return new KeysetCursor(at, UUID.fromString(parts[2]));
        } catch (IllegalArgumentException | DateTimeException exception) {
            throw ApiException.invalidField("cursor", "INVALID", "is not a valid cursor");
        }
    }

    /** The opaque form returned as {@code nextCursor}. */
    public String encode() {
        String raw = at.getEpochSecond() + SEPARATOR + at.getNano() + SEPARATOR + id;

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Elements after this cursor in {@link #newestFirst} order: older ones, and those as old with a
     * smaller id.
     */
    public <T> Specification<T> after(String timestampProperty) {
        return (root, query, cb) ->
                cb.or(
                        cb.lessThan(root.<Instant>get(timestampProperty), at),
                        cb.and(
                                cb.equal(root.get(timestampProperty), at),
                                cb.lessThan(root.<UUID>get("id"), id)));
    }
}
